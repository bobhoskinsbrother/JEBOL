Rebol [title: "Local web socket clients of the dev tools' service"]

import 'httpd
do %owner-link.reb

service-socket: make object! [
    server: none
    owner-path: none
    viewer-path: none
    browser-origins: collect [
        foreach origin split any [get-env "JEBOL_WORKBENCH_ORIGINS" ""] " " [
            if any [find/match origin "https://" find/match origin "http://"] [keep origin]
        ]
    ]
    peers: copy []
    limit: 1048576
    watched: none
    private-folder: none

    new-key: func [/local bytes] [
        bytes: make binary! 32
        loop 32 [append bytes (random/secure 256) - 1]
        enbase/flat bytes 16
    ]

    claim-folder: func [folder /local before status] [
        if exists? folder [return false]
        unless on-windows [
            return zero? call/wait/output/error reduce [
                "/bin/mkdir" "-m" "700" to-local-file folder
            ] none none
        ]
        before: get-env "JEBOL_SERVICE_FOLDER"
        set-env "JEBOL_SERVICE_FOLDER" to-local-file folder
        status: attempt [
            call/wait/output/error reduce [
                to-local-file join dirize to-rebol-file get-env "SystemRoot" %System32/WindowsPowerShell/v1.0/powershell.exe
                "-NoProfile" "-NonInteractive" "-Command" {
                    $ErrorActionPreference = 'Stop'
                    $user = [Security.Principal.WindowsIdentity]::GetCurrent().User
                    $acl = [Security.AccessControl.DirectorySecurity]::new()
                    $acl.SetAccessRuleProtection($true, $false)
                    $acl.SetOwner($user)
                    $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new(
                        $user, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow'))
                    $target = $env:JEBOL_SERVICE_FOLDER.TrimEnd('\')
                    $temp = $target + [Guid]::NewGuid().ToString()
                    [IO.Directory]::CreateDirectory($temp, $acl) | Out-Null
                    try { [IO.Directory]::Move($temp, $target) }
                    catch { [IO.Directory]::Delete($temp); throw }
                }
            ] none none
        ]
        set-env "JEBOL_SERVICE_FOLDER" before
        status = 0
    ]

    is-abandoned: func [folder /local file] [
        file: folder/connection.reb
        loop 100 [
            if exists? file [break]
            wait 0.05
        ]
        any [not exists? file empty? read file owner-link/is-service-gone]
    ]

    remove-folder: func [folder] [
        foreach file [%connection.reb %starting.reb] [
            if exists? folder/:file [delete folder/:file]
        ]
        delete folder
    ]

    has-successor: func [/local file] [
        file: private-folder/connection.reb
        all [
            exists? file
            not find to string! read file next owner-path
        ]
    ]

    start: func [/local folder owner viewer port problem] [
        if server [return "The service is already listening."]
        make-dir/deep own-folder
        folder: join own-folder %service/
        if all [exists? folder is-abandoned folder] [remove-folder folder]
        unless claim-folder folder [return "The service folder is already in use or cannot be secured."]
        private-folder: folder
        if error? problem: try [
            owner: new-key
            viewer: new-key
            port: listen owner viewer
            save private-folder/starting.reb reduce ['port port 'owner owner 'llm viewer]
            rename private-folder/starting.reb private-folder/connection.reb
            true
        ] [
            close-listener
            return form problem
        ]
        true
    ]

    listen: func [owner viewer] [
        owner-path: join "/" owner
        viewer-path: join "/" viewer
        watched: now/precise
        server: serve-http/no-wait [
            port: 0
            listen: 127.0.0.1
            origins: []
            actor: [
                on-header: func [ctx /local allowed? owner? origin] [
                    allowed?: service-socket/accepts? ctx
                    owner?: strict-equal? service-socket/owner-path to string! ctx/inp/target/original
                    ctx/inp/target/original: "/"
                    either allowed? [
                        if all [
                            owner?
                            origin: select ctx/inp/header 'Origin
                            find/case service-socket/browser-origins origin
                        ] [
                            ctx/config: copy ctx/config
                            ctx/config/origins: reduce [origin]
                        ]
                        actor/ws-handshake ctx
                        if ctx/out/status = 101 [service-socket/join-client ctx owner?]
                    ] [
                        ctx/close?: true
                        ctx/out/status: 403
                    ]
                ]
                on-read-websocket: func [ctx final? opcode] [
                    service-socket/receive ctx final? opcode
                ]
            ]
        ]
        server/extra/config/max-content: limit
        query server/extra/subport 'local-port
    ]

    accepts?: func [ctx /local path] [
        path: to string! ctx/inp/target/original
        all [
            not service/stopped?
            ctx/inp/method = "GET"
            "websocket" = select ctx/inp/header 'Upgrade
            select ctx/inp/header 'Sec-WebSocket-Key
            any [strict-equal? path owner-path strict-equal? path viewer-path]
        ]
    ]

    writer: closure [peer] [
        func [message /local bytes size] [
            bytes: to binary! messages/write-message message
            size: length? bytes
            append peer/outgoing #{81}
            case [
                size < 126 [append peer/outgoing size]
                size <= 65535 [append peer/outgoing join #{7E} skip to binary! size 6]
                true [append peer/outgoing join #{7F} to binary! size]
            ]
            append peer/outgoing bytes
        ]
    ]

    join-client: func [ctx owner? /local peer] [
        peer: make object! [
            port: none client: none incoming: none outgoing: copy #{} closing?: false
        ]
        foreach port server/state [if same? ctx port/extra [peer/port: port break]]
        peer/client: either owner? [
            service/connect "Owner" 'all writer peer
        ] [service/connect/llm "LLM" [] writer peer]
        append peers peer
    ]

    refuse: func [peer code] [
        peer/closing?: true
        append peer/outgoing join #{8802} skip to binary! code 6
    ]

    receive: func [ctx final? opcode /local peer] [
        foreach item peers [if same? ctx item/port/extra [peer: item break]]
        if any [not peer peer/closing?] [exit]
        switch/default opcode [
            1 [
                if peer/incoming [refuse peer 1002 exit]
                peer/incoming: copy #{}
            ]
            0 [unless peer/incoming [refuse peer 1002 exit]]
            9 [
                if any [not final? 125 < length? ctx/inp/content] [refuse peer 1002 exit]
                append peer/outgoing #{8A}
                append peer/outgoing length? ctx/inp/content
                append peer/outgoing ctx/inp/content
                exit
            ]
            10 [exit]
        ] [refuse peer 1003 exit]
        if limit < ((length? peer/incoming) + length? ctx/inp/content) [refuse peer 1009 exit]
        append peer/incoming ctx/inp/content
        if final? [
            service/take-message peer/client peer/incoming
            peer/incoming: none
        ]
    ]

    serve: func [/local problem deadline] [
        problem: try [
            while [not service/stopped?] [take-turn]
            deadline: now/precise + 0:00:02
            while [all [not empty? peers now/precise < deadline]] [wait-for-clients]
            true
        ]
        close-listener
        if error? problem [do problem]
    ]

    wait-for-clients: does [
        wait [server server/extra/subport 0.05]
        remove-each peer peers [
            unless find/same server/state peer/port [service/disconnect peer/client true]
        ]
    ]

    take-turn: does [
        wait-for-clients
        unless service/stopped? [
            commands/poll
            if 0:00:00.5 < difference now/precise watched [
                service/watch-files
                watched: now/precise
            ]
            service/check-idle now/precise
        ]
        foreach peer peers [
            unless empty? peer/outgoing [
                if service/stopped? [refuse peer 1000]
                if peer/closing? [peer/port/extra/close?: true]
                write peer/port copy peer/outgoing
                clear peer/outgoing
            ]
        ]
    ]

    close-listener: does [
        foreach peer peers [service/disconnect peer/client]
        clear peers
        if server [
            foreach port copy server/state [try [close port]]
            close server
        ]
        server: none
        if private-folder [
            unless has-successor [remove-folder private-folder]
            private-folder: none
        ]
        owner-path: viewer-path: none
    ]
]
