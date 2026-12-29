Rebol [title: "The workbench's owner connection to the local service"]

unless select system/schemes 'ws [import 'websocket]

owner-link: make object! [
    socket: none
    heard: copy []
    lost?: false
    usual-wait: 0:00:10
    hex: charset "0123456789abcdefABCDEF"

    connect: func [/local kept number key deadline first-message] [
        unless all [
            kept: attempt [transcode read join own-folder %service/connection.reb]
            parse kept ['port set number integer! 'owner set key string! 'llm string!]
            number > 0 number <= 65535
            parse key [64 hex]
        ] [return "Cannot read the dev tools' service connection file."]
        if error? try [
            socket: open to url! ajoin ["ws://127.0.0.1:" number "/" key]
        ] [return "Cannot connect to the dev tools' service."]
        attach socket
        deadline: now/precise + usual-wait
        while [all [empty? heard not lost? now/precise < deadline]] [wait [socket 0.05]]
        first-message: take heard
        unless all [
            block? first-message
            messages/is-event first-message
            first-message/1 = 'service-version
            first-message/5 = messages/version
        ] [
            disconnect
            return "The dev tools' service did not answer with a compatible message version."
        ]
        true
    ]

    attach: closure [port /local awake] [
        awake: :port/awake
        port/awake: func [event /local message] [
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
