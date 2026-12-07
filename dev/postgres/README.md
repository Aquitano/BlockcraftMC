# Moving the data from MariaDB

The plugins ran on MariaDB before they moved to PostgreSQL. `mariadb.load` copies that database's rows into the new
one with [pgloader](https://pgloader.io). LuckPerms moves with its own export instead, because its PostgreSQL tables
differ from its MariaDB ones.

The copy keeps the table and column names. The OG tags and other backfills of the old migrations are already rows in
MariaDB, so they come along.

## Steps

Run them on the host where the old `mariadb` container still runs, from a checkout of this branch; a worktree beside
the live checkout will do for every step except 4. The commands reach the live project by its names,
`blockcraftmc-*` and `blockcraftmc_default`. `TARGET_URL` names the PostgreSQL database that receives the rows, so the
same steps fill the local `postgres` service, a Neon branch for a rehearsal, and Neon at the cutover. For a hosted
database, set it now, with the direct host from its connection string, not Neon's `-pooler` one:

```sh
TARGET_URL="postgresql://<user>:endpoint=<endpoint id>;<password>@<host>/<database>?sslmode=require"
psql() { docker run --rm -i --network blockcraftmc_default postgres:18-alpine psql "${TARGET_URL:?}" "$@"; }
```

For the local `postgres` service, set it after step 4, once that container exists.

The endpoint ID is the first part of Neon's host, such as `ep-cool-darkness-123456`. Neon's pgloader guide puts it in
front of the password, and psql accepts the same URL.

1. Back up MariaDB with the root password the container already has:
   `docker exec blockcraftmc-mariadb-1 sh -c 'mariadb-dump -uroot -p"$MARIADB_ROOT_PASSWORD" blockcraft' > blockcraft.sql`.
2. Export LuckPerms on the old proxy: `lp export luckperms-move`. The file lands in the proxy's `plugins/luckperms/`.
3. Stop every server and the old proxy. A rehearsal skips this and leaves the network running.
4. Stage the plugins of this branch, start its proxy once on the empty target with `docker compose up -d velocity` and
   wait until it has started; it creates every table. Then stop it with `docker compose stop velocity`.
   - For the local service this happens in the live checkout, and Compose leaves the old `mariadb` container running as
     an orphan; keep it until the end. Then set the target. If this prints `no password`, stop: `TARGET_URL` stays
     unset, so no later step can reach another database by mistake.

     ```sh
     unset TARGET_URL
     password=$(docker exec blockcraftmc-postgres-1 printenv POSTGRES_PASSWORD) && [ -n "$password" ] &&
       TARGET_URL="postgresql://blockcraft:$password@postgres:5432/blockcraft" || echo "no password"
     psql() { docker run --rm -i --network blockcraftmc_default postgres:18-alpine psql "${TARGET_URL:?}" "$@"; }
     ```

   - For a hosted database, run it on the host that will run the network, from the checkout whose `.env` names the
     database ([Database](../../README.md#database)). Never start a second proxy on the live host: it would compete
     for port 25565, or replace the live one under the same project name.
5. Check MariaDB's UUID columns first. PostgreSQL stores UUIDs as `uuid`, and the copy stops at the first value that
   does not read as one. This lists every such value in a column of 36 characters, all of which hold UUIDs except
   `bc_nicks.rank_group`; fix or delete those rows in MariaDB until it prints nothing:

   ```sh
   docker exec -i blockcraftmc-mariadb-1 sh -c 'mariadb -uroot -p"$MARIADB_ROOT_PASSWORD" -NBr blockcraft' <<'SQL' \
     | docker exec -i blockcraftmc-mariadb-1 sh -c 'mariadb -uroot -p"$MARIADB_ROOT_PASSWORD" -t blockcraft'
   SET SESSION group_concat_max_len = 1000000;
   SELECT CONCAT(GROUP_CONCAT(CONCAT('SELECT ''', table_name, '.', column_name, ''' AS uuid_column, `', column_name,
            '` AS value FROM `', table_name, '` WHERE `', column_name, '` NOT RLIKE ''^[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}$''')
            SEPARATOR ' UNION ALL '), ';')
   FROM information_schema.columns
   WHERE table_schema = 'blockcraft' AND character_maximum_length = 36 AND table_name NOT LIKE 'luckperms%'
     AND NOT (table_name = 'bc_nicks' AND column_name = 'rank_group');
   SQL
   ```

   `vcoins` refuses a negative balance now, so this must print nothing as well:

   ```sh
   docker exec blockcraftmc-mariadb-1 sh -c \
     'mariadb -uroot -p"$MARIADB_ROOT_PASSWORD" -t blockcraft -e "SELECT UUID, NAME, COINS FROM VCOINS WHERE COINS < 0"'
   ```

   Then copy the rows. pgloader reaches MariaDB on the project's network, with the password its container has:

   ```sh
   docker run --rm --network blockcraftmc_default -v "$PWD/dev/postgres:/load:ro" \
     -e MARIADB_URL="mysql://blockcraft:$(docker exec blockcraftmc-mariadb-1 printenv MARIADB_PASSWORD)@mariadb:3306/blockcraft" \
     -e POSTGRES_URL="${TARGET_URL:?}" \
     ghcr.io/dimitri/pgloader:latest pgloader /load/mariadb.load
   ```

6. See what stayed behind, a table no plugin creates any more, then drop the staging schema:

   ```sh
   psql -c "SELECT table_name FROM information_schema.tables
     WHERE table_schema = 'mariadb' EXCEPT SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'"
   psql -c "DROP SCHEMA mariadb CASCADE"
   ```

7. Start the proxy on the target and run `lp import luckperms-move` once, then start the rest. A proxy on another host
   needs the export first: `docker cp blockcraftmc-velocity-1:/server/plugins/luckperms/luckperms-move.json.gz .` here,
   `docker compose cp luckperms-move.json.gz velocity:/server/plugins/luckperms/` there.

After the real cutover, not after a rehearsal, remove only the old database container on this host, so nothing else
here starts again: `docker stop blockcraftmc-mariadb-1 && docker rm blockcraftmc-mariadb-1`. Once nothing is missing,
remove its volume `blockcraftmc_mariadb` too.

The load runs again from scratch whenever it is repeated: every shared table is emptied before it is filled. A
rehearsal on a Neon branch runs the same steps that the cutover later runs against the main branch.

## Limits

- MariaDB hands out times in Europe/Berlin, and the load reads them in that zone. A time stored during the hour the
  clocks go back in October is ambiguous and may land an hour off.
- Tables named `luckperms_*` and the old `bc_schema_migrations` are not copied.
