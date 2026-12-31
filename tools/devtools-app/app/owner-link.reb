Rebol [title: "The workbench's owner connection to the local service"]

unless select system/schemes 'ws [import 'websocket]

owner-link: make object! [
    socket: none
    heard: copy []
    lost?: false
    usual-wait: 0:00:10
    hex: charset "0123456789abcdefABCDEF"

    local-address: func [/local kept number key] [
        if error? kept: try [transcode read join own-folder %service/connection.reb] [
            return join "Cannot read the dev tools' service connection file. " form kept
        ]
        unless all [
            parse kept ['port set number integer! 'owner set key string! 'llm string!]
            number > 0 number <= 65535
            parse key [64 hex]
        ] [return "The dev tools' service connection file is not valid."]
        to url! ajoin ["ws://127.0.0.1:" number "/" key]
    ]

    await-message: func [/local deadline] [
        deadline: now/precise + usual-wait
        while [all [empty? heard not lost? now/precise < deadline]] [wait [socket 0.05]]
        take heard
    ]

    greet: func [address [url!]] [
        disconnect
        lost?: false
        if error? try [socket: open address] [
            lost?: true
            return none
        ]
        attach socket
        await-message
    ]

    is-service-gone: func [/local address gone] [
        address: local-address
        if string? address [return false]
        gone: all [not greet address lost?]
        disconnect
        true? gone
    ]

    connect: func [/at address [url!] /local version permissions] [
        disconnect
        address: either at [address] [local-address]
        if string? address [return address]
        unless version: greet address [
            disconnect
            return "Cannot reach the service. Check the URL and owner key."
        ]
        unless all [
            messages/is-event version
            version/1 = 'service-version
            version/5 = messages/version
        ] [
            disconnect
            return "The dev tools' service did not answer with a compatible message version."
        ]
        permissions: await-message
        unless permissions = [permissions all] [
            disconnect
            return "The service requires an owner key."
        ]
        true
    ]

    notice-refusal: closure [port /local beneath awake] [
        unless all [object? port/extra port? beneath: select port/extra 'connection] [exit]
        awake: :beneath/awake
        beneath/awake: func [event] [
            if all [
                find [close error] event/type
                not port/extra/handshake
                same? port owner-link/socket
            ] [owner-link/lost?: true]
            awake event
        ]
    ]

    attach: closure [port /local awake] [
        notice-refusal port
        awake: :port/awake
        port/awake: func [event /local message] [
            unless same? port owner-link/socket [return true]
            if find [close error] event/type [owner-link/lost?: true return true]
            if :awake [awake event]
            if find [connect read] event/type [
                while [not empty? port/data] [
                    message: messages/read-message take port/data
                    if message [append/only owner-link/heard message]
                ]
                read port
            ]
            true
        ]
    ]

    disconnect: does [
        if socket [attempt [close socket]]
        socket: none
        clear heard
        lost?: true
    ]

    send: func [request] [
        if any [lost? not socket] [return false]
        write socket messages/write-message request
        true
    ]

    deliver: func [action [any-function!]] [
        while [not empty? heard] [action take heard]
    ]
]
