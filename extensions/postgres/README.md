# The Postgres extension

`jebol-postgres.jar` connects a script to a PostgreSQL server. It has the
`postgres` module, whose commands are those of JEBOL's SQLite extension, and the
`postgres://` scheme of
[Rebol-Postgres](https://github.com/Oldes/Rebol-Postgres). It uses
[pgjdbc](https://github.com/pgjdbc/pgjdbc) 42.7.15, and is tested against
PostgreSQL 18.7.

It runs on Linux, Mac and Windows. A browser cannot open the connection it needs,
so a site cannot use it, and it is not on Android or iOS.

## Running with it

The jar and the library it needs are built into one folder. Put that folder
beside JEBOL's jar, named `jebol-postgres`, and `import 'postgres` finds it.

```sh
./gradlew jar :extensions:postgres:assembleExtension
cp -r extensions/postgres/build/jebol-extension build/libs/jebol-postgres
java --enable-native-access=ALL-UNNAMED -jar build/libs/jebol-core-3.22.5.jar script.r3
```

`jebol-full` finds it the same way. The first option stops Java warning that
JEBOL calls the system's own libraries.

Without the jar, `import 'postgres` raises `cannot-open` and names it. A packaged
desktop app includes it when `app.reb` lists `postgres` in `requires`.

## The address

```
postgres://user:password@host:port/database?option=value&option=value
```

The user and password are `postgres` when the address has none, the port is 5432,
and the database has the user's name. Write a special character in the user,
password or database as a percent escape: `%40` for `@`.

| Option | What it does | Without it |
| --- | --- | --- |
| `database` | the database, instead of the path | the path |
| `sslmode` | `disable`, `prefer` or `require`; anything else is refused | `disable` |
| `auth` | the sign-ins the server may ask for: `scram`, `md5`, `cleartext` | `scram` and `md5`, and `cleartext` over TLS or to this machine |
| `connect-timeout` | seconds to wait for a connection | 10 |
| `query-timeout` | seconds to wait for a query, which is then cancelled | no limit for the commands, 15 for the scheme |
| `application_name` | the name the server shows for the connection | none |
| `search_path` | the schemas to look in, separated by commas | the server's |
| `row` | for the scheme: `flat`, `block` or `map` | `flat` |
| `decode` | for the scheme: `off` or `basic` | `off` |

**`disable` sends everything in the clear.** Use `sslmode=require` for a server on
another machine. The certificate is checked, as it is for https; `--cafile` adds an
authority.

### A user and password of their own

`open/with` takes the user and password in a block, as strings or words. They are
sent as they are, with no percent escapes, and used in place of the address's. Use it
for a login read from a file or a secret store.

```rebol
postgres: import 'postgres
login: ["postgres" "password"]
db: postgres/open/with postgres://localhost/postgres login
postgres/close db
;== unset
```

The scheme takes them in the port's spec:

```rebol
pg: open append decode-url postgres://localhost/postgres?row=map [user: login/1 pass: login/2]
close pg
```

## The commands

The module exports nothing, so its `open` and `close` do not hide the natives of
the same name. Keep the module in a word and call the commands through it.

```rebol
postgres: import 'postgres
db: postgres/open postgres://postgres:password@localhost/postgres
postgres/exec db {
    CREATE TEMP TABLE products (id serial PRIMARY KEY, name text NOT NULL, price numeric);
    INSERT INTO products (name, price) VALUES ('kettle', 24.5), ('toaster', 31), ('mug', 6.25);
}
;== unset
```

`exec` runs any number of statements and prints any rows, a `name = value` line for
each column and an empty line after each row.

`eval` runs one statement and returns its rows in one flat block:

```rebol
postgres/eval db {SELECT name, price FROM products ORDER BY price}
;== ["mug" 6.25 "kettle" 24.5 "toaster" 31.0]
```

A statement that returns no columns returns the number of rows it changed:

```rebol
postgres/eval db {UPDATE products SET price = price * 2 WHERE price < 10}
;== 1
```

### Parameters

Put the SQL in a block with `$1`, `$2` and so on where each value goes. The value
is sent apart from the SQL, so nothing in it can be read as SQL. A word or a path
is looked up first.

```rebol
cheapest: 12.5
postgres/eval db [{SELECT name FROM products WHERE price >= $1 ORDER BY name} cheapest]
;== ["kettle" "mug" "toaster"]
```

Give values for several runs one after another, or in a block for each run. A run
with too few values uses NULL for the rest:

```rebol
postgres/eval db [
    {INSERT INTO products (name, price) VALUES ($1, $2)}
    ["teapot" 18.0]
    ["spoon" 2.5]
    ["saucer"]
]
;== 3
postgres/eval db {SELECT name FROM products WHERE price IS NULL}
;== ["saucer"]
```

`RETURNING` gives the id of a new row:

```rebol
postgres/eval db [{INSERT INTO products (name, price) VALUES ($1, $2) RETURNING id} "plate" 9]
;== [7]
```

A parameter may be an `integer!`, `decimal!`, `percent!`, `money!`, `logic!`,
`binary!`, `date!`, `time!`, any string or none.

### What comes back

| Postgres | REBOL |
| --- | --- |
| `smallint`, `integer`, `bigint`, `oid` | `integer!` |
| `real`, `double precision`, `numeric` | `decimal!` |
| `boolean` | `logic!` |
| `bytea` | `binary!` |
| `date`, `timestamp`, `timestamptz` | `date!` |
| `time` | `time!` |
| NULL | none |
| anything else | `string!`, as the server writes it |

```rebol
postgres/eval db {SELECT 42, 1.5, 'text', true, '\xCAFE'::bytea, '2026-12-19'::date, NULL}
;== [42 1.5 "text" #(true) #{CAFE} 19-Dec-2026 _]
```

A value the datatype cannot hold, such as the date `infinity`, comes back as the
server's text. `numeric` can have more digits than `decimal!`; `SELECT price::text`
returns them all.

### Prepared statements

`prepare` prepares a statement once. `step` returns the next row, then none when
there are no more, and `reset` starts it again. `/rows` returns that many rows, or
all that are left for a count below one.

```rebol
by-price: postgres/prepare db {SELECT name FROM products WHERE price < $1 ORDER BY price}
postgres/columns by-price
;== ["name"]
postgres/step/with by-price [20]
;== ["spoon"]
postgres/step/rows by-price 0
;== ["plate" "mug" "teapot"]
postgres/step by-price
;== _
postgres/finalize by-price
;== unset
```

### Errors and transactions

A command that fails raises `command-fail`. Its argument starts with the server's
five-character SQLSTATE:

```rebol
e: try [postgres/eval db {INSERT INTO products (name) VALUES (NULL)}]
copy/part e/arg1 16
;== "[POSTGRES] 23502"
```

Send `BEGIN`, `COMMIT` and `ROLLBACK` for a transaction. After an error inside one,
the server refuses everything until `ROLLBACK`.

```rebol
postgres/eval db "BEGIN"
postgres/eval db "DELETE FROM products"
postgres/eval db "ROLLBACK"
postgres/eval db "SELECT count(*) FROM products"
;== [7]
postgres/close db
;== unset
```

`info` returns the driver's version, or with `/of` a description of a connection or
a prepared statement.

## The scheme

Importing the module also makes the `postgres://` scheme. `write` runs a query and
returns a map.

```rebol
pg: open postgres://postgres:password@localhost/postgres?row=map&decode=basic
result: write pg "SELECT 1 AS id, 'kettle' AS name"
result/rows/1/name
;== "kettle"
result/command-tag
;== "SELECT 1"
```

| Key | Its value |
| --- | --- |
| `rows` | the rows, as `row` and `decode` ask: one flat block, a block for each row, or a map for each row |
| `columns` | a map for each column: `name`, `table-oid`, `attr-number`, `type-oid`, `type-size`, `type-mod`, `format` |
| `command-tag`, `row-count` | what the server says it did, and the number in it |
| `more?` | true when a cursor has rows left |
| `notices` | a map for each notice |
| `runtime` | the server's settings |

Without `decode=basic` every value is the server's text.

`write` also takes a block:

| Block | What it does |
| --- | --- |
| `[EXEC "sql" [values]]` | runs a statement with parameters |
| `[PREPARE name "sql"]`, `[EXECUTE name [values]]`, `[DEALLOCATE name]` | keeps a statement by name |
| `[CURSOR name "sql" [values] 100]`, `[FETCH name]`, `[CLOSE-CURSOR name]` | returns rows 100 at a time, inside `BEGIN` and `COMMIT` |
| `[ASYNC query :on-done :on-error]` | runs a query while the script goes on |
| `[ASYNC-STREAM query :on-row :on-done :on-error 100]` | calls back for each row, reading 100 at a time |

Values in these blocks are sent as they are written; a word is not looked up. Use
`reduce` to look words up.

```rebol
found: write pg reduce ['EXEC "SELECT $1::int * 2 AS double" reduce [21]]
found/rows/1/double
;== 42
```

An error is `access/protocol`, and its `arg1` is a map of the server's fields:

```rebol
e: try [write pg "SELEC 1"]
e/arg1/sql-state
;== "42601"
```

### Queries that finish later

`ASYNC` returns at once. The callbacks run while the script waits on the port.

```rebol
names: copy []
done?: false
on-row: func [row] [append names row/name]
on-done: func [result] [done?: true]
on-error: func [error] [print error/message done?: true]
write pg [ASYNC-STREAM "SELECT 'item ' || n AS name FROM generate_series(1, 3) n" :on-row :on-done :on-error 100]
while [not done?] [wait pg]
names
;== ["item 1" "item 2" "item 3"]
```

`postgres/cancel pg` cancels the query that is running.

### Notifications

```rebol
heard: none
on-price: func [note] [heard: note/payload]
postgres/listen pg "prices" :on-price
postgres/notify pg "prices" "kettle 22.50"
while [none? heard] [wait pg]
heard
;== "kettle 22.50"
postgres/unlisten pg "prices"
close pg
```

## Security

`secure` is asked about the address, without its password, before anything is sent.
An embedding host must grant the network, and the certificates for TLS. The driver
reads no password file, service file or `PG` environment variable.

A server chooses how it is given the password, so one that is not the server you
meant could ask for it in the clear. Without TLS it gets the password itself only on
this machine, or when the address says `auth=cleartext`.

## Where JEBOL differs from Rebol-Postgres

- TLS certificates are checked, and an `sslmode` it does not know is refused.
- A query that times out is cancelled, so its rows never reach the next query.
- A wrong password is the server's own error.
- `notify` sends the payload given, and `listen` keeps the handler given.
- With `decode=basic`, false is false rather than none, and text keeps its spaces.
- With `row=map`, a column whose name is no word has a string as its key, and
  `FETCH` keeps the columns' names.
- A stream read in parts works outside `BEGIN`.

`spec/postgres.allium` has every rule.

It does not do `COPY` through the connection, client certificates, Kerberos, or
pools of connections.

## Licences

Rebol-Postgres is MIT; its scheme is carried here, changed as its first lines say,
with its licence beside it in the jar. pgjdbc is BSD-2-Clause, and its jar has its
licence.
