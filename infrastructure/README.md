# Infrastructure

`docker-compose.yml` runs only PostgreSQL for native development. `compose.full.yml` runs PostgreSQL, the built Java API and the built React app through Nginx on localhost. Redis is an optional native hint bus; it is not necessary for booking correctness. No Kafka or hosted paid service is required. See [deployment, migration and backup instructions](../docs/deployment.md).
