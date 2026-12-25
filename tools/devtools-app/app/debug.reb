Rebol [title: "The debugger, as an editor of the Debug Adapter Protocol"]

import 'json

debugger: make object! [
    connection: none
    is-stopped: false
    asked: 0
    waiting: make map! []
    leaving: copy []
    is-sending: false
    heard: make binary! 4096
    breakpoints: copy []

    when-stopped: func [reason text] []
    when-going-on: does []
    when-lost: does []
    when-refused: func [why] []
    when-breakpoint-moved: func [id stands line] []
    when-ready: does []
    when-printed: func [text] []
    when-worked: func [by text] []

    connect: func [port-number [integer!]] [
        lose
        connection: open to url! join "tcp://127.0.0.1:" port-number
        connection/awake: func [event] [hear event false]
    ]

    lose: func [/local port] [
        if port: connection [
            connection: none
            is-stopped: is-sending: false
            clear heard
            clear leaving
            waiting: make map! []
            try [close port]
        ]
    ]

    hear: func [event /local port] [
        port: event/port
        switch event/type [
            lookup [open port]
            connect [greet]
            read [
                append heard port/data
                clear port/data
                foreach message take-messages [receive message]
                if connection [read port]
            ]
            wrote [
                is-sending: false
                either empty? leaving [read port] [send-next]
            ]
            close error [
                if connection [
                    lose
                    when-lost
                ]
            ]
        ]
    ]

    take-messages: func ["Takes each whole message out of what was heard." /local size start] [
        collect [
            while [
                all [
                    parse heard [thru "Content-Length: " copy size some digits thru "^M^/^M^/" start: to end]
                    size: to integer! to string! size
                    size <= length? start
                ]
            ] [
                keep decode 'json to string! copy/part start size
                remove/part heard skip start size
            ]
        ]
    ]

    send: func [name [string!] arguments [map!] /then action [any-function!] /local json] [
        unless connection [exit]
        asked: asked + 1
        if then [put waiting asked :action]
        json: to binary! encode 'json make map! reduce [
            'seq asked 'type "request" 'command name 'arguments arguments
        ]
        append leaving join to binary! rejoin ["Content-Length: " length? json "^M^/^M^/"] json
        unless is-sending [send-next]
    ]

    send-next: does [
        is-sending: true
        write connection take leaving
    ]

    receive: func [message /local action] [
        switch message/type [
            "response" [
                action: select waiting message/request_seq
                remove/key waiting message/request_seq
                either message/success [
                    if :action [action message/body]
                ] [
                    when-refused message/message
                ]
            ]
            "event" [hear-event message/event message/body]
        ]
    ]

    hear-event: func [name body] [
        switch name [
            "initialized" [
                give-breakpoints
                send "configurationDone" make map! []
                send "checkFiles" make map! []
                when-ready
            ]
            "stopped" [
                is-stopped: true
                when-stopped body/reason select body 'text
            ]
            "continued" [go-past-stop]
            "output" [when-printed body/output]
            "workNoted" [when-worked body/by body/text]
            "breakpoint" [
                when-breakpoint-moved body/breakpoint/id body/breakpoint/verified select body/breakpoint 'line
            ]
            "terminated" "exited" [go-past-stop]
        ]
    ]

    go-past-stop: does [
        is-stopped: false
        when-going-on
    ]

    greet: does [
        send "initialize" make map! ["adapterID" "jebol" "clientName" "JEBOL Devtools" "linesStartAt1" #(true)]
        send "attach" make map! []
    ]

    list-paths: does [
        unique collect [foreach [path line stands id condition message] breakpoints [keep path]]
    ]

    has-breakpoint: func [path [file!] line [integer!] /local at] [
        at: breakpoints
        forskip at 6 [
            if all [at/1 = path at/2 = line] [return at]
        ]
        none
    ]

    change-breakpoint: func [
        "Sets a breakpoint at a line, or takes away the one that is there."
        path [file!] line [integer!] /local at
    ] [
        either at: has-breakpoint path line [
            remove/part at 6
        ] [
            append breakpoints reduce [path line true none none none]
        ]
        give-breakpoints-in path
    ]

    describe-breakpoint: func [
        "Says when a breakpoint stops, or what it prints in place of stopping."
        path [file!] line [integer!] condition [string! none!] message [string! none!] /local at
    ] [
        unless at: has-breakpoint path line [
            append breakpoints reduce [path line true none none none]
            at: has-breakpoint path line
        ]
        at/5: condition
        at/6: message
        give-breakpoints-in path
    ]

    give-breakpoints: does [
        foreach path list-paths [give-breakpoints-in path]
    ]

    give-breakpoints-in: closure [path [file!] /local wanted lines described] [
        wanted: copy []
        lines: copy []
        foreach [each line stands id condition message] breakpoints [
            if each = path [
                append lines line
                described: make map! reduce ['line line]
                if condition [described/condition: condition]
                if message [described/logMessage: message]
                append wanted described
            ]
        ]
        send/then "setBreakpoints" make map! reduce [
            'source make map! reduce ['path to-local-file path]
            'breakpoints wanted
        ] func [body /local at] [
            repeat n length? lines [
                if at: has-breakpoint path lines/:n [
                    at/3: body/breakpoints/:n/verified
                    at/4: body/breakpoints/:n/id
                    at/2: any [select body/breakpoints/:n 'line at/2]
                ]
            ]
            when-breakpoint-moved none none none
        ]
    ]

    stop-at-errors: func [filters [block!]] [
        send "setExceptionBreakpoints" make map! reduce ['filters filters]
    ]

    go-on: func [how [string!]] [
        send/then how make map! [threadId 1] func [body] [go-past-stop]
    ]

    pause: does [send "pause" make map! [threadId 1]]
    start-again: does [send "restart" make map! []]
    let-go: does [send "disconnect" make map! []]

    ask-calls: closure [action [any-function!]] [
        send/then "stackTrace" make map! [threadId 1] func [body] [action body/stackFrames]
    ]

    ask-scopes: closure [frame [integer!] action [any-function!]] [
        send/then "scopes" make map! reduce ['frameId frame] func [body] [action body/scopes]
    ]

    ask-parts: closure [reference [integer!] action [any-function!]] [
        send/then "variables" make map! reduce ['variablesReference reference] func [body] [action body/variables]
    ]

    change-value: func [reference [integer!] name [string!] value [string!] action [any-function!]] [
        send/then "setVariable" make map! reduce ['variablesReference reference 'name name 'value value] :action
    ]

    evaluate: func [source [string!] frame [integer!] action [any-function!]] [
        send/then "evaluate" make map! reduce ['expression source 'frameId frame 'context "repl"] :action
    ]
]
