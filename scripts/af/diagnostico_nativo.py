"""Ensaio nativo Windows de RF02, sessão, navegador e carga, com encerramento em finally."""
import json, os, pathlib, secrets, socket, subprocess, sys, tempfile
from http.client import HTTPConnection
from http.cookies import SimpleCookie

root = pathlib.Path.cwd()
artifacts = pathlib.Path(os.environ.get('AF_QA_OUTPUT', root / 'docs/af/evidencias/integracao-final'))
artifacts.mkdir(parents=True, exist_ok=True)
sys.path.insert(0, str(root / 'services/spring-ai/scripts'))
from test_lab import wait_for, stop, free_port

def get(port, path, expected, body=None, headers=None):
    conn = HTTPConnection('127.0.0.1', port, timeout=15)
    try:
        fields = dict(headers or {})
        if body is not None:
            fields['Content-Type'] = 'application/json'
        conn.request('GET' if body is None else 'POST', path, None if body is None else json.dumps(body), fields)
        response = conn.getresponse()
        raw = response.read()
        assert response.status == expected, (path, expected, response.status)
        return json.loads(raw) if raw else None, response.getheader('Set-Cookie')
    finally:
        conn.close()

def main():
    with tempfile.TemporaryDirectory(prefix='skillpath-af-native-') as temp:
        temp = pathlib.Path(temp)
        ports = set()
        while len(ports) < 2:
            ports.add(free_port())
        core_port, ml_port = sorted(ports)
        env = dict(os.environ, PYTHONUTF8='1', OPENBLAS_NUM_THREADS='1', OMP_NUM_THREADS='1',
                   AF_AUTH_JWT_SECRET=secrets.token_hex(32), AF_LAB_ENABLED='true',
                   AF_LAB_ANA_PASSWORD=secrets.token_hex(32), AF_LAB_BIA_PASSWORD=secrets.token_hex(32),
                   AF_ML_URL=f'http://127.0.0.1:{ml_port}', ML_MODEL_DIR=str(temp/'models'),
                   AF_ML_INTERNAL_TOKEN=secrets.token_hex(32))
        env['ML_INTERNAL_TOKEN'] = env['AF_ML_INTERNAL_TOKEN']
        env['RNF01_TOKEN'] = env['AF_ML_INTERNAL_TOKEN']
        env['RNF01_PASSWORD'] = env['AF_LAB_ANA_PASSWORD']
        jre = os.getenv('AF_QA_JAVA', 'java')
        py = sys.executable
        core = ml = None
        evidence = []
        def start(label, args, cwd):
            with (temp / (label + '.log')).open('wb') as log:
                return subprocess.Popen(args, cwd=cwd, env=env, stdout=log, stderr=subprocess.STDOUT,
                                        creationflags=subprocess.CREATE_NO_WINDOW)
        def benchmark(label, port, mode, legacy=None):
            if legacy:
                opts = dict(env, RNF01_URL=f'http://127.0.0.1:{port}/internal/v1/classificacoes',
                            RNF01_OUTPUT=str(artifacts / (label + '.json')))
                command = [py, str(legacy)]
            else:
                opts = env
                command = [py, str(root/'services/ml/scripts/load_test_rnf01.py'),
                           '--base-url', f'http://127.0.0.1:{port}', '--mode', mode,
                           '--output', str(artifacts/(label+'.json'))]
            subprocess.run(command, env=opts, check=True, timeout=105, creationflags=subprocess.CREATE_NO_WINDOW)
        try:
            subprocess.run([py, '-c', 'from app.ml_pipeline import ModelRegistry; ModelRegistry(__import__("os").environ["ML_MODEL_DIR"]).obter_modelo_ativo()'],
                           cwd=root/'services/ml', env=env, check=True, timeout=35)
            ml = start('ml', [py, '-m', 'uvicorn', 'app.main:app', '--port', str(ml_port), '--workers', '4',
                              '--backlog', '1024', '--no-access-log'], root/'services/ml')
            core = start('core', [str(jre), '-Xmx384m', '-jar', str(root/'target/devops-0.0.1-SNAPSHOT.jar'),
                                 f'--server.port={core_port}', '--server.address=127.0.0.1',
                                 '--server.tomcat.threads.max=' + env.get('AF_QA_TOMCAT_THREADS', '200'),
                                 '--spring.datasource.username=sa','--spring.datasource.password=',
                                 '--af.training.dispatch.enabled=false','--b1.dispatch.enabled=false',
                                 f'--spring.datasource.url=jdbc:h2:file:{(temp/"core").as_posix()};MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE'], root)
            wait_for(ml_port, '/health', ml)
            wait_for(core_port, '/actuator/health', core)
            ana, cookie = get(core_port,'/api/af/sessao',200,{'usuario':'ana','senha':env['AF_LAB_ANA_PASSWORD']})
            bia, _ = get(core_port,'/api/af/sessao',200,{'usuario':'bia','senha':env['AF_LAB_BIA_PASSWORD']})
            assert ana['alunoId'] != bia['alunoId'] and 'HttpOnly' in cookie and 'SameSite=Strict' in cookie
            token = SimpleCookie(cookie)['skillpath_af'].value
            get(core_port,'/api/af/sessao',200,headers={'Cookie':'skillpath_af='+token})
            consulta = {'alunoId':ana['alunoId'],'competencias':[{'codigo':'JAVA','pontuacao':84}]}
            auth = {'Authorization':'Bearer '+token}
            inference,_ = get(core_port,'/api/af/competencias/classificar',200,consulta, auth)
            get(core_port,'/api/af/competencias/classificar',403,dict(consulta,alunoId=bia['alunoId']), auth)
            evidence.append({'caso':'sessao_e_rf02_nativos','status':200,'inferencia':inference,'outroTitular':403})
            if len(sys.argv) > 1 and sys.argv[1] == '--browser':
                env['AF_UI_BASE_URL'] = f'http://127.0.0.1:{core_port}'
                env['AF_UI_PASSWORD'] = env['AF_LAB_ANA_PASSWORD']
                browser = subprocess.run(['node',str(root/'scripts/af/test_ui.cjs')],env=env,timeout=90, capture_output=True, text=True, check=False,
                               creationflags=subprocess.CREATE_NO_WINDOW)
                if browser.returncode:
                    raise RuntimeError(browser.stderr)
                (artifacts/'interface-nativa.json').write_text(browser.stdout, encoding='utf-8')
            legacy = temp/'legacy-load.py'
            command = ['git','show','706a551:services/ml/scripts/load_test_rnf01.py']
            legacy.write_bytes(subprocess.check_output(command, cwd=root))
            benchmark('rnf01-nativo-ml-gerador-historico', ml_port, 'ml', legacy)
            benchmark('rnf01-nativo-ml', ml_port, 'ml')
            benchmark('rnf01-nativo-core', core_port, 'core')
            benchmark('rnf01-nativo-core-repeticao', core_port, 'core')
        finally:
            for process in (core, ml):
                if process is not None:
                    stop(process)
            for port in ports:
                with socket.socket() as probe:
                    assert probe.connect_ex(('127.0.0.1', port)) != 0, port
            evidence.append({'caso':'recursos_encerrados','portas':sorted(ports)})
            if len(evidence)>1:
                (artifacts/'rf02-nativo.jsonl').write_text('\n'.join(json.dumps(item,ensure_ascii=False) for item in evidence)+'\n',encoding='utf-8')
            if sys.exc_info()[0]:
                for name in ('core','ml'):
                    file = temp/(name+'.log')
                    if file.exists():
                        print('\n'+name, file.read_text(encoding='utf-8',errors='replace')[-3800:],file=sys.stderr)

if __name__ == '__main__':
    main()

