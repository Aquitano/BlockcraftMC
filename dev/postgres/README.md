# Moving the data from MariaDB

The plugins ran on MariaDB before they moved to PostgreSQL. `mariadb.load` copies that database's rows into the new
one with [pgloader](https://pgloader.io). LuckPerms moves with its own export instead, because its PostgreSQL tables
differ from its MariaDB ones.

The copy keeps the table and column names. The OG tags and other backfills of the old migrations are already rows in
MariaDB, so they come along.

## Steps

On the host that runs the network, from the checkout, with the old `mariadb` container still running:

1. Back up MariaDB with the root password the container already has:
   `docker compose exec -T mariadb sh -c 'mariadb-dump -uroot -p"$MARIADB_ROOT_PASSWORD" blockcraft' > blockcraft.sql`.
2. Export LuckPerms on the proxy: `lp export luckperms-move`. The file lands in the proxy's `plugins/luckperms/`.
3. Stop every server and the proxy, then check out the PostgreSQL branch and stage the plugins.
4. Start the proxy on the empty PostgreSQL once (`docker compose up -d velocity`) and wait until it has started; it
   creates every table. Then stop everything but `postgres`. Compose leaves the old `mariadb` container running as an
   orphan; keep it until the end.
5. Check MariaDB's UUID columns first. PostgreSQL stores UUIDs as `uuid`, and the copy stops at the first value that
   does not read as one. This lists every such value in a column of 36 characters, all of which hold UUIDs except
   `bc_nicks.rank_group`; fix or delete those rows in MariaDB until it prints nothing:

   ```sh
   docker compose exec -T mariadb sh -c 'mariadb -uroot -p"$MARIADB_ROOT_PASSWORD" -NBr blockcraft' <<'SQL' \
     | docker compose exec -T mariadb sh -c 'mariadb -uroot -p"$MARIADB_ROOT_PASSWORD" -t blockcraft'
   SET SESSION group_concat_max_len = 1000000;
   SELECT CONCAT(GROUP_CONCAT(CONCAT('SELECT ''', table_name, '.', column_name, ''' AS uuid_column, `', column_name,
            '` AS value FROM `', table_name, '` WHERE `', column_name, '` NOT RLIKE ''^[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}$''')
            SEPARATOR ' UNION ALL '), ';')
   FROM information_schema.columns
   WHERE table_schema = 'blockcraft' AND character_maximum_length = 36 AND table_name NOT LIKE 'luckperms%'
     AND NOT (table_name = 'bc_nicks' AND column_name = 'rank_group');
   SQL
   ```

   Then copy the rows. Both containers are on the project's network, both use `DB_PASSWORD`, and the PostgreSQL user
   owns the database. The password comes from the running container, because `docker run` does not read `.env`:

   ```sh
   DB_PASSWORD=$(docker compose exec -T postgres printenv POSTGRES_PASSWORD)
   docker run --rm --network blockcraftmc_default -v "$PWD/dev/postgres:/load:ro" \
     -e MARIADB_URL="mysql://blockcraft:${DB_PASSWORD:?}@mariadb:3306/blockcraft" \
     -e POSTGRES_URL="postgresql://blockcraft:${DB_PASSWORD:?}@postgres:5432/blockcraft" \
     ghcr.io/dimitri/pgloader:latest pgloader /load/mariadb.load
   ```

6. See what stayed behind, a table no plugin creates any more, then drop the staging schema:

   ```sh
   docker compose exec -T postgres psql -U blockcraft -d blockcraft -c "SELECT table_name FROM information_schema.tables
     WHERE table_schema = 'mariadb' EXCEPT SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'"
   docker compose exec -T postgres psql -U blockcraft -d blockcraft -c "DROP SCHEMA mariadb CASCADE"
   ```

7. Start the proxy, run `lp import luckperms-move` once, then start the rest. Afterwards remove the old container with
   `docker compose up -d --remove-orphans` and, once nothing is missing, its volume `blockcraftmc_mariadb`.

The load runs again from scratch whenever it is repeated: every shared table is emptied before it is filled.

## Onto a hosted database

Run the steps above against the local `postgres` service, then move the finished database in one piece:

```sh
docker compose exec -T postgres pg_dump -U blockcraft -Fc blockcraft > blockcraft.dump
pg_restore --no-owner --no-acl -d "postgresql://<user>:<password>@<host>/<database>?sslmode=require" blockcraft.dump
```

LuckPerms' tables travel inside the dump, so the import in step 7 happens once, on the local database. `<host>` is the
direct host, not Neon's `-pooler` one, the same the plugins use ([Database](../../README.md#database)).

## Limits

- MariaDB hands out times in Europe/Berlin, and the load reads them in that zone. A time stored during the hour the
  clocks go back in October is ambiguous and may land an hour off.
- Tables named `luckperms_*` and the old `bc_schema_migrations` are not copied.
