# The Vault extension

`jebol-vault.jar` reads secrets and short-lived database logins from a
[HashiCorp Vault](https://www.vaultproject.io) or [OpenBao](https://openbao.org)
server. It is written in REBOL and needs no other library.

It runs on Linux, Mac and Windows. It is not on the web, Android or iOS, where the
person using the app could read what it fetched.

## Running with it

The jar is in the distribution's `extensions` folder. To build it, and put it beside
JEBOL's jar:

```sh
./gradlew jar :extensions:vault:assembleExtension
cp -r extensions/vault/build/jebol-extension build/libs/jebol-vault
```

A packaged desktop app includes it when `app.reb` lists `vault` in `requires`.

## Signing in

The module exports nothing. Keep it in a word and call its functions through it.

`open` signs in and returns a session. Give it a token, or a block of an AppRole's role
id and secret id:

```rebol
vault: import 'vault
session: vault/open https://vault.example.com:8200 read/string %vault-token
session: vault/open https://vault.example.com:8200 [role-id secret-id]
```

| Refinement | What it does |
| --- | --- |
| `/mount path` | where the AppRole sign-in is mounted, when not at `approle` |
| `/namespace name` | the namespace every request is made in |
| `/clear-text` | allows `http` to another machine, which shows every secret to the network |

The session renews its token as it is used, once two thirds of the token's time have
gone. When the token has met its longest life, a session opened with an AppRole signs
in again, so its secret id must allow more than one use. A token given to `open` is used
until it ends.

`open` asks the server how long a token lasts, which Vault's `default` policy allows.

## Reading a secret

`read` returns a secret from a key/value store, version 2, as a map:

```rebol
secret: vault/read session "shop/mail"
secret/password
;== "p@ss:w/rd"
```

`/version number` reads an older version, and `/mount store` another store than `secret`.

## Database logins

`issue-login` asks a database engine for a login that lasts a while. It returns an object
with `user`, `password` and `ends`, the date and time the login stops working. `/mount`
names an engine other than `database`.

```rebol
postgres: import 'postgres
login: vault/issue-login session "shop-app"
db: postgres/open/with postgres://localhost/postgres reduce [login/user login/password]
```

Call `refresh-login` often: before each piece of work, or once a minute. It asks the
server nothing until two thirds of the lease have gone. Then it renews the lease, or gets
a new login when the lease can be renewed no more. It returns true when the user and
password are new, and the script then connects again:

```rebol
refresh-connection: does [
    if vault/refresh-login session login [
        postgres/close db
        db: postgres/open/with postgres://localhost/postgres reduce [login/user login/password]
    ]
]
refresh-connection
postgres/eval db "SELECT 'still here'"
;== ["still here"]
```

If the server cannot be reached, `refresh-login` raises an error and leaves the login as
it was. The script can go on with it until `login/ends`, and call again.

## Errors

An error is `access/protocol`, with the server's status, its own words and the path asked
for:

```rebol
e: try [vault/read session "nothing/here"]
e/arg1
;== {[VAULT] 404 nothing there: secret/data/nothing/here}
```

## Security

- `http` is refused, except to this machine or with `/clear-text`. Certificates are
  checked, as for any https address; `--cafile` adds an authority.
- `secure` is asked about the server's address, as for any https request.
- The token, the role id and the secret id are in no address and no error, and `probe` of
  a session does not show them. The session still holds them, so another script in the
  same interpreter could find them.
- A redirect is reported and not followed, since the token would go to a server the
  script did not name. A standby server must forward requests, as Vault's do unless told
  not to.

An embedding host must grant the network, the certificates for `https`, and the clock,
which says when a token or a login is due.

`spec/vault.allium` has every rule.

It does not write secrets, read a key/value store of version 1, use static database roles
or wrapped replies, or sign in by any other means.
