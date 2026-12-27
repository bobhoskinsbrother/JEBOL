Rebol [title: "The dev tools' service"]

do %messages.reb

service: make object! [
    clients: copy []
    stopped?: false
    release: form system/version

    connect: func [
        name [string!]
        permissions [word! block!]
        send [any-function!]
        /local client
    ] [
        if stopped? [cause-error 'user 'message "The service has stopped"]
        unless any [
            permissions = 'all
            all [block? permissions parse permissions messages/abilities]
        ] [cause-error 'user 'message "Unknown client permissions"]
        client: make object! [name: none permissions: none current-app: none send: none]
        client/name: copy name
        client/permissions: either block? permissions [copy permissions] [permissions]
        client/send: :send
        append clients client
        client/send reduce ['service-version 'release release 'messages messages/version]
        client/send reduce ['permissions either block? permissions [copy permissions] [permissions]]
        client/send copy/deep [recent-apps []]
        client/send copy [current-app none]
        client
    ]

    disconnect: func [client [object!] /local connected] [
        if connected: find/same clients client [remove connected]
    ]

    can-request?: func [client [object!] ability [word!]] [
        any [
            client/permissions = 'all
            all [ability <> 'owner find client/permissions ability]
        ]
    ]

    stop-service: func [client [object!] number [integer!] /local connected] [
        stopped?: true
        client/send reduce [number 'succeeded]
        foreach connected copy clients [
            connected/send copy/deep [service-stopped reason "stop-service was requested"]
        ]
    ]

    take-message: func [
        client [object!]
        text [string! binary!]
        /local request number name ability reason
    ] [
        unless find/same clients client [exit]
        request: messages/read-message text
        unless all [request integer? first request] [
            client/send copy/deep [message-rejected reason "a request must be one block beginning with its number"]
            exit
        ]
        number: first request
        name: second request
        ability: messages/check-request request
        reason: case [
            string? ability [ability]
            not can-request? client ability [ajoin [name " requires " ability " permission"]]
            stopped? ["the service has stopped"]
            name = 'stop-service [stop-service client number exit]
            true [ajoin [name " is not available yet"]]
        ]
        client/send reduce [number 'failed 'reason reason]
    ]
]
