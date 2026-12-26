import 'json

read-clock: does [now/precise]

refuse: func [reason [string! block!]] [
    cause-error 'access 'protocol append copy "[VAULT] " either block? reason [ajoin reason] [reason]
]

local-server: [
    "http://" ["localhost" | "127." 1 3 digit #"." 1 3 digit #"." 1 3 digit | "[::1]"]
    opt [#":" some digit] any #"/"
]

digit: charset "0123456789"

check-address: func [
    "Returns the address without the slash at its end, once it is known to keep a secret"
    address [url!]
    clear-text [logic! none!]
] [
    unless any [
        find/match address https://
        parse address local-server
        all [clear-text find/match address http://]
    ] [
        refuse "http sends secrets in the clear; use https, or open/clear-text"
    ]
    address: copy address
    while [#"/" = last address] [take/last address]
    address
]

escape-path: func [
    "Returns a path with every part escaped"
    path [any-string!]
    /local parts
] [
    parts: split to string! path #"/"
    if empty? parts [parts: [""]]
    foreach part parts [
        if find ["" "." ".."] part [refuse ["not a path: " mold to string! path]]
    ]
    combine/with map-each part parts [enhex part] #"/"
]

time-lease: func [
    "Returns when a lease ends and when to renew it: once two thirds of it have gone"
    seconds [integer!]
    renewable [logic! none!]
    /local started
] [
    started: read-clock
    object compose either seconds > 0 [
        [
            lasts: (to time! seconds)
            ends: (started + to time! seconds)
            renew-at: (started + to time! seconds * 2 / 3)
            renewable: (true? renewable)
        ]
    ] [
        [lasts: 0:00 ends: _ renew-at: _ renewable: #(false)]
    ]
]

is-due?: func [lease [object!]] [
    to logic! all [lease/renew-at lease/renew-at <= read-clock]
]

was-extended?: func [
    "Did renewing gain a tenth of the lease? Less says that it has met its longest life"
    old [object!]
    new [object!]
] [
    any [none? new/ends (difference new/ends old/ends) > (old/lasts / 10)]
]

read-reply: func [
    "Returns what a reply's JSON says, or an empty map for a reply that is not Vault's"
    octets
    /local said
] [
    said: attempt [decode 'json octets]
    either map? said [said] [make map! []]
]

send: func [
    "Sends one request and returns its status and what the reply says"
    address [url!]
    headers [block!]
    method [word!]
    path [string!]
    body [map! none!]
    /local port reply
] [
    port: make port! rejoin [address "/v1/" path]
    port/spec/redirect?: off
    reply: write/all port reduce [method headers either body [encode 'json body] [#{}]]
    reduce [
        reply/1
        either find [301 302 303 307 308] reply/1 [
            make map! reduce ['errors reduce [ajoin ["sent on to " select reply/2 'Location]]]
        ] [read-reply reply/3]
    ]
]

refuse-status: func [
    status [integer!]
    said [map!]
    path [string!]
    /local words
] [
    words: copy []
    if block? said/errors [foreach each said/errors [if string? each [append words each]]]
    refuse [
        status " " case [
            not empty? words [combine/with words ", "]
            status = 404 ["nothing there"]
            true [any [select system/catalog/http-status-codes status "no reason given"]]
        ] ": " path
    ]
]

check-reply: func [
    "Returns what a reply says, or raises the server's reason"
    reply [block!]
    path [string!]
] [
    if reply/1 >= 300 [refuse-status reply/1 reply/2 path]
    reply/2
]

find-in-reply: func [
    "Returns the map under a key of a reply, once it holds everything needed"
    said [map!]
    key [word!]
    needed [block!]
    path [string!]
] [
    said: select said key
    unless all [
        map? said
        foreach name needed [unless select said name [break/return false] true]
    ] [
        refuse ["200 not a reply of Vault's: " path]
    ]
    said
]

state-form: object [
    address:
    namespace:
    token:
    lease:
    role:
    mount: _
    sign-ins: 0
]

session-form: object [
    address: _
    kept: _
    state: does [kept]
]

login-form: object [
    user:
    password:
    ends:
    role:
    mount:
    lease-id:
    lease:
    signed-in-as: _
]

name-headers: func [state [object!]] [
    collect [
        keep [X-Vault-Request: "true"]
        if state/namespace [keep reduce [quote X-Vault-Namespace: state/namespace]]
    ]
]

ask: func [
    "Sends a request with the session's token, and returns the status and what the reply says"
    state [object!]
    method [word!]
    path [string!]
    body [map! none!]
] [
    send state/address append name-headers state reduce [quote X-Vault-Token: state/token] method path body
]

take-token: func [
    "Keeps the token a reply has, and returns its lease"
    state [object!]
    said [map!]
    path [string!]
] [
    said: find-in-reply said 'auth [client_token] path
    state/token: said/client_token
    time-lease any [said/lease_duration 0] said/renewable
]

sign-in: func [
    "Signs in with the role id and the secret id"
    state [object!]
    /local path said
] [
    path: ajoin ["auth/" escape-path state/mount "/login"]
    said: check-reply send state/address name-headers state 'POST path make map! reduce [
        'role_id state/role/1
        'secret_id state/role/2
    ] path
    state/lease: take-token state said path
    state/sign-ins: state/sign-ins + 1
]

look-token-up: func [
    "Asks how long the token the script gave lasts"
    state [object!]
    /local path said
] [
    path: "auth/token/lookup-self"
    said: find-in-reply check-reply ask state 'GET path _ path 'data [ttl] path
    state/lease: time-lease said/ttl said/renewable
    state/sign-ins: 1
]

is-in-trouble?: func [status [integer!]] [
    any [status = 429 status >= 500]
]

renew-token: func [
    "Returns false once the token can be given no more time"
    state [object!]
    /local path reply lease
] [
    unless state/lease/renewable [return false]
    path: "auth/token/renew-self"
    reply: ask state 'POST path make map! []
    if is-in-trouble? reply/1 [return true]
    if reply/1 >= 300 [return false]
    lease: take-token state reply/2 path
    also was-extended? state/lease lease state/lease: lease
]

stay-signed-in: func [state [object!]] [
    if all [is-due? state/lease not renew-token state] [
        either state/role [sign-in state] [state/lease/renew-at: _]
    ]
]

find-earlier: func [one [date! none!] other [date! none!]] [
    case [
        none? one [other]
        none? other [one]
        true [min one other]
    ]
]

lease-login: func [
    "Asks for a new login and returns it"
    state [object!]
    role [string!]
    mount [string!]
    /local path said data lease
] [
    path: ajoin [escape-path mount "/creds/" escape-path role]
    stay-signed-in state
    said: check-reply ask state 'GET path _ path
    data: find-in-reply said 'data [username password] path
    lease: time-lease any [said/lease_duration 0] said/renewable
    make login-form compose [
        user: (data/username)
        password: (data/password)
        ends: (find-earlier lease/ends state/lease/ends)
        role: (role)
        mount: (mount)
        lease-id: (said/lease_id)
        lease: (lease)
        signed-in-as: (state/sign-ins)
    ]
]

renew-login: func [
    "Returns true if the login's lease was given more time"
    state [object!]
    login [object!]
    /local reply lease
] [
    unless login/lease/renewable [return false]
    reply: ask state 'POST "sys/leases/renew" make map! reduce ['lease_id login/lease-id]
    unless all [reply/1 < 300 integer? reply/2/lease_duration] [return false]
    lease: time-lease reply/2/lease_duration reply/2/renewable
    unless was-extended? login/lease lease [return false]
    login/lease: lease
    true
]

open: func [
    "Signs in to a Vault or OpenBao server and returns the session"
    address [url!] "https://vault.example.com:8200"
    login [string! block!] "A token, or a block of a role id and a secret id, as strings or words"
    /mount "Where the AppRole sign-in is mounted, when not at approle"
    path [string!]
    /namespace
    name [string!]
    /clear-text "Allow http to another machine, which shows every secret to the network"
    /local state
] [
    login: either block? login [reduce login] [trim/with copy login "^- ^/^M"]
    unless either block? login [
        all [2 = length? login string? login/1 string? login/2 not empty? login/1 not empty? login/2]
    ] [not empty? login] [
        refuse "sign in with a token, or a block of a role id and a secret id"
    ]
    state: make state-form [namespace: name]
    state/address: check-address address clear-text
    either block? login [
        state/role: login
        state/mount: any [path "approle"]
        sign-in state
    ] [
        state/token: login
        look-token-up state
    ]
    address: make session-form compose [address: (state/address) kept: (state)]
    protect/hide in address 'kept
    address
]

read: func [
    "Returns a secret from a key/value store, version 2, as a map"
    session [object!]
    path [string!]
    /version "The version to read, when not the newest"
    number [integer!]
    /mount "Where the store is mounted, when not at secret"
    store [string!]
    /local state asked
] [
    asked: ajoin [escape-path any [store "secret"] "/data/" escape-path path]
    state: session/state
    stay-signed-in state
    select find-in-reply
        check-reply ask state 'GET either version [ajoin [asked "?version=" number]] [asked] _ asked
        'data [data] asked
        'data
]

issue-login: func [
    "Returns a short-lived database login: an object with user, password and ends"
    session [object!]
    role [string!]
    /mount "Where the database engine is mounted, when not at database"
    engine [string!]
] [
    lease-login session/state role any [engine "database"]
]

refresh-login: func [
    "Renews a login's lease once two thirds of it have gone, or replaces the login. Returns true if its user and password are new"
    session [object!]
    login [object!]
    /local state new
] [
    state: session/state
    stay-signed-in state
    if all [
        login/signed-in-as = state/sign-ins
        any [not is-due? login/lease renew-login state login]
    ] [
        login/ends: find-earlier login/lease/ends state/lease/ends
        return false
    ]
    new: lease-login state login/role login/mount
    foreach field words-of new [set in login field get in new field]
    true
]
