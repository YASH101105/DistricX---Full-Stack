# Native development on macOS or Linux

Use Java 25, Maven, Node 24, npm, Python 3.9 or newer and a running PostgreSQL 17 server. The PostgreSQL client tools must be on your PATH. On a Homebrew Mac, select the installed JDK and start PostgreSQL if necessary.

```sh
export JAVA_HOME="$(brew --prefix openjdk@25)/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$(brew --prefix postgresql@17)/bin:$PATH"
brew services start postgresql@17
pg_isready -h 127.0.0.1
```

## First setup

From the repository root, generate a private .env and create the database once. These SQL commands assume the default database and role names and a local PostgreSQL administrator. If you already have a database, keep it and configure DB_URL, DB_USER and DB_PASSWORD to match. Never commit .env.

```sh
./scripts/init-env.sh
set -a
. ./.env
set +a
psql -X -v ON_ERROR_STOP=1 -d postgres <<'SQL'
\getenv dx_password DB_PASSWORD
CREATE ROLE districtx LOGIN PASSWORD :'dx_password';
CREATE DATABASE districtx OWNER districtx;
SQL
```

## Start and check

```sh
mvn -f backend/pom.xml verify
npm --prefix frontend ci
npm --prefix frontend run build
python3 scripts/run_native.py
```

The launcher reads .env as key/value data. Exported settings take priority. It starts the packaged API with a 256 MB heap limit, waits for database readiness and starts Vite on loopback. The default ports are 8080 for Java and 8088 for the browser. Override with `--api-port 18103 --web-port 14176` if needed. Ctrl-C stops both child services and keeps your database running. Rebuild the JAR after backend changes.

From a second terminal, adjust these ports to match the launcher.

```sh
API_URL=http://127.0.0.1:8080 WEB_URL=http://127.0.0.1:8088 ./scripts/smoke.sh
```

Register at /account and enter the token from the newest matching verify file in AUTH_DEV_MAIL_DIR. The default is .districtx-mail. Reset tokens also stay private there. Open a movie, select the date and screening, choose seats or Preview 360°, then reserve and review the demo total. My bookings contains your ticket and refund history. No real admission or payment is available.
