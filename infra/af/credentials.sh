umask 077

generate() {
    if [ ! -s "$1" ]; then
        value=$(od -An -N32 -tx1 /dev/urandom | tr -d ' \n')
        [ "${#value}" -eq 64 ]
        publish "$1" "$value"
    fi
}

publish() {
    printf '%s' "$2" > "$1.tmp"
    chmod 0444 "$1.tmp"
    mv -f "$1.tmp" "$1"
}

generate /secrets/db/admin
generate /secrets/db/core
generate /secrets/db/ai
generate /secrets/core/af.auth.jwt-secret
generate /secrets/core/af.ia.internal-token
generate /secrets/core/af.ia.approval-secret
generate /secrets/core/af.ml.internal-token
generate /secrets/core/af.lab.ana-password
generate /secrets/core/af.lab.bia-password
generate /secrets/broker/password

publish /secrets/core/spring.datasource.password "$(cat /secrets/db/core)"
publish /secrets/ai/spring.datasource.password "$(cat /secrets/db/ai)"
for key in af.auth.jwt-secret af.ia.internal-token af.ia.approval-secret; do
    publish "/secrets/ai/$key" "$(cat "/secrets/core/$key")"
done
publish /secrets/ml/token "$(cat /secrets/core/af.ml.internal-token)"
broker_url="amqp://skillpath:$(cat /secrets/broker/password)@rabbitmq:5672/"
publish /secrets/core/af.rabbitmq.url "$broker_url"
publish /secrets/worker/url "$broker_url"
