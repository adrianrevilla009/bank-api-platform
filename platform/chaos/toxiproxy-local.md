# Caos en local con Toxiproxy (sin Kubernetes)

Colocar Toxiproxy entre payments-service y accounts-service y añadir latencia:

    toxiproxy-cli create accounts --listen 0.0.0.0:18081 --upstream accounts-service:8081
    toxiproxy-cli toxic add accounts -t latency -a latency=2000

Con `ACCOUNTS_URL=http://toxiproxy:18081` en payments-service, comprobar que el circuito se abre y que los reintentos
con la misma Idempotency-Key no duplican retenciones.
