Rebol [title: "The debugger, as an editor of the Debug Adapter Protocol"]

import 'json

debugger: make object! [
    app: none
    in-view?: false
    error-filter: 'uncaught
    connection: none
    listen-port: none
    is-stopped: false
    run-number: 0
    stop-number: 0
    calls: none
    window-read: none
    evaluation: none
    last-steps: none
    steps-done?: false
    references: make map! []
    destination: none
    asked: 0
    waiting: make map! []
    outstanding: make map! []
    leaving: copy []
    is-sending: false
    heard: make binary! 4096
    breakpoints: copy []

    when-stopped: func [reason text] []
    when-going-on: does []
    when-lost: does []
    when-refused: func [why] []
    when-breakpoint-moved: func [id stands line /local at] [
        if id [
            at: breakpoints
            forskip at 6 [
                if at/4 = id [
                    at/3: stands
                    if line [at/2: line]
                ]
            ]
        ]
        if app [publish-breakpoints]
    ]
    when-ready: does []
    when-printed: func [text] []
    when-worked: func [by text] []

    belongs-to-app: func [path] [
        all [
            find/match/case path app/folder
            find/case/skip app/files skip path length? app/folder 2
        ]
    ]

    attach-app: func [selected] [
        app: selected
        references: make map! []
        breakpoints: copy []
        waiting: make map! []
        outstanding: make map! []
        leaving: copy []
        heard: make binary! 4096
        foreach saved settings/breakpoints [
            if belongs-to-app saved/1 [
                append breakpoints reduce [saved/1 saved/2 true none saved/3 saved/4]
            ]
        ]
    ]

    list-breakpoints: func [/local row] [
        reduce ['breakpoints collect [
            foreach [path line stands id condition message] breakpoints [
                row: reduce [
                    copy skip path length? app/folder line
                    either all [connection stands id] ['verified] ['pending]
                ]
                if condition [append row reduce ['condition condition]]
                if message [append row reduce ['message message]]
                keep/only row
            ]
        ]]
    ]

    publish-breakpoints: func [/local kept] [
        kept: copy settings/breakpoints
        remove-each saved kept [belongs-to-app saved/1]
        foreach [path line stands id condition message] breakpoints [
            append/only kept reduce [path line condition message]
        ]
        settings/breakpoints: kept
        keep-settings
        service/notify-clients app list-breakpoints
    ]

    configure: func [client request /local path line options paths] [
        if request/2 = 'pause-on-errors [
            error-filter: request/3
            apply-filter
            return true
        ]
        if request/3 [
            unless find/case/skip app/files request/3 2 [return "Choose a script in the app."]
            path: join app/folder request/3
        ]
        line: request/4
        if all [line line < 1] [return "A line number must be positive."]
        either request/2 = 'set-breakpoint [
            options: make map! skip request 4
            describe-breakpoint path line options/condition options/message
            publish-breakpoints
            if connection [
                put outstanding asked reduce [client request/1]
                return 'pending
            ]
            reduce ['pending line]
        ] [
            paths: either path [reduce [path]] [list-paths]
            remove-each [file number stands id condition message] breakpoints [
                all [any [not path strict-equal? path file] any [not line line = number]]
            ]
            foreach file paths [give-breakpoints-in file]
            publish-breakpoints
            true
        ]
    ]

    apply-filter: does [
        if connection [
            stop-at-errors switch error-filter [
                uncaught [["uncaught"]]
                every [["every"]]
                none [[]]
            ]
        ]
    ]

    connect: func [port-number [integer!]] [
        lose
        connection: open to url! join "tcp://127.0.0.1:" port-number
        listen-port: port-number
        connection/awake: func [event] [hear event false]
    ]

    reply: func [sequence result /local pending] [
        if pending: select outstanding sequence [
            remove/key outstanding sequence
            if pending/3 = 'files [statuses/forget pending/4]
            if pending/3 = 'evaluation [
                if all [evaluation/resume? connection is-stopped] [app-windows/resume app/debug stop-number]
                evaluation: none
                if result = 'pending [exit]
            ]
            if pending/3 = 'windows [app-windows/finish pending/4 result exit]
            service/answer pending/1 pending/2 result
        ]
    ]

    lose: func [/local port at] [
        listen-port: none
        if port: connection [
            connection: none
            clear references
            destination: none
            is-stopped: is-sending: false
            clear heard
            clear leaving
            waiting: make map! []
            try [close port]
            foreach sequence keys-of outstanding [reply sequence "Debugger disconnected."]
            at: breakpoints
            forskip at 6 [at/4: none]
            if app [service/notify-clients app list-breakpoints]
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
                    if app [commands/lost-run app]
                    if in-view? [when-lost]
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
                    if all [destination destination/3 = message/request_seq] [restore-breakpoints]
                    either select outstanding message/request_seq [
                        reply message/request_seq any [message/message "The debugger refused."]
                    ] [if in-view? [when-refused message/message]]
                ]
            ]
            "event" [hear-event message/event message/body]
        ]
    ]

    hear-event: func [name body] [
        switch name [
            "initialized" [
                give-breakpoints
                apply-filter
                send "configurationDone" make map! []
                send/then "checkFiles" make map! [] func [body] [if app [statuses/checked app body]]
                if in-view? [when-ready]
            ]
            "runWaits" [if app [app/waits?: true]]
            "runEnded" [
                if all [app any [not body/run body/run >= run-number]] [
                    app-windows/cancel window-read
                    paused-values/expire app/debug
                    is-stopped: false
                    commands/set-state app reduce ['ended 'reason any [body/ending "Done"]]
                ]
            ]
            "runBegan" [
                if all [app app/run-options body/run >= run-number] [
                    app-windows/cancel window-read
                    paused-values/expire app/debug
                    run-number: body/run
                    is-stopped: false
                    statuses/start-run app
                    commands/set-state app commands/run-state app/run-options 'running
                ]
            ]
            "stopped" [
                if app [paused-values/expire app/debug]
                restore-breakpoints
                is-stopped: true
                calls: none
                stop-number: stop-number + 1
                if all [window-read app-windows/at-stop window-read body/reason] [exit]
                either all [app app/run-options] [
                    app/waits?: false
                    report-stop stop-number body/reason select body 'text
                ] [if in-view? [when-stopped body/reason select body 'text]]
            ]
            "continued" [go-past-stop]
            "output" [
                if evaluation [append evaluation/output body/output]
                if all [app not evaluation] [commands/debug-output app body/output]
                if in-view? [when-printed body/output]
            ]
            "workNoted" [
                if app [service/notify-clients app reduce ['action-performed 'by body/by 'description body/text]]
            ]
            "breakpoint" [
                when-breakpoint-moved body/breakpoint/id body/breakpoint/verified select body/breakpoint 'line
            ]
            "terminated" "exited" [go-past-stop]
        ]
    ]

    describe-calls: func [frames /local path file] [
        collect [
            foreach frame frames [
                file: %""
                if all [
                    frame/source
                    frame/source/path
                    path: clean-path to-rebol-file frame/source/path
                    belongs-to-app path
                ] [file: copy skip path length? app/folder]
                keep/only reduce [frame/id frame/name file frame/line]
            ]
        ]
    ]

    list-calls: closure [client number /local stop] [
        unless is-stopped [return "Pause the app first."]
        if calls [return reduce [copy/deep calls]]
        stop: stop-number
        ask-calls func [frames] [
            either all [is-stopped stop = stop-number] [
                app/debug/calls: describe-calls frames
                service/answer client number reduce [copy/deep app/debug/calls]
            ] [service/answer client number "The app continued."]
        ]
        'pending
    ]

    report-stop: closure [number reason text] [
        ask-calls func [frames /local state frame] [
            unless all [is-stopped number = stop-number] [exit]
            app/debug/calls: describe-calls frames
            state: copy [paused]
            if all [frame: first app/debug/calls not empty? frame/3] [append state reduce [frame/3 frame/4]]
            append state 'reason
            append state switch/default reason [
                "exception" [reduce ['error any [text "Error"]]]
                "breakpoint" ['breakpoint]
                "step" ['step]
                "entry" ['start]
            ] ['request]
            commands/set-state app state
        ]
    ]

    go-past-stop: does [
        unless all [window-read window-read/acting?] [app-windows/cancel window-read]
        if app [paused-values/expire app/debug]
        is-stopped: false
        calls: none
        if all [app app/run-options app/state/1 = 'paused] [
            commands/set-state app commands/run-state app/run-options 'running
        ]
        if in-view? [when-going-on]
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
        at/4: none
        give-breakpoints-in/answer path line
    ]

    give-breakpoints: does [
        foreach path list-paths [give-breakpoints-in path]
    ]

    wanted-in: func [path /local wanted described] [
        wanted: copy []
        foreach [each line stands id condition message] breakpoints [
            if strict-equal? each path [
                described: make map! reduce ['line line]
                if condition [described/condition: condition]
                if message [described/logMessage: message]
                append wanted described
            ]
        ]
        if all [destination strict-equal? destination/1 path] [
            remove-each point wanted [point/line = destination/2]
            append wanted make map! reduce ['line destination/2]
        ]
        make map! reduce [
            'source make map! reduce ['path to-local-file path]
            'breakpoints wanted
        ]
    ]

    give-breakpoints-in: closure [path [file!] /answer requested /local wanted lines sequence] [
        unless connection [exit]
        sequence: asked + 1
        wanted: wanted-in path
        lines: collect [foreach point wanted/breakpoints [keep point/line]]
        send/then "setBreakpoints" wanted func [body /local at point] [
            repeat n length? lines [
                if at: has-breakpoint path lines/:n [
                    at/3: body/breakpoints/:n/verified
                    at/4: body/breakpoints/:n/id
                    at/2: any [select body/breakpoints/:n 'line at/2]
                ]
            ]
            when-breakpoint-moved none none none
            if answer [
                point: pick body/breakpoints index? find lines requested
                reply sequence reduce [
                    either point/verified ['verified] ['pending]
                    any [select point 'line requested]
                ]
            ]
        ]
    ]

    stop-at-errors: func [filters [block!]] [
        send "setExceptionBreakpoints" make map! reduce ['filters filters]
    ]

    restore-breakpoints: func [/local path] [
        if destination [
            path: destination/1
            destination: none
            give-breakpoints-in path
        ]
    ]

    run-to: closure [client request options /local path sequence] [
        unless find/case/skip app/files request/3 2 [return "Choose a script in the app."]
        if request/4 < 1 [return "A line number must be positive."]
        path: join app/folder request/3
        sequence: asked + 1
        app/debug/destination: reduce [path request/4 sequence]
        put outstanding sequence reduce [client request/1]
        send/then "setBreakpoints" wanted-in path func [body /local point] [
            point: last body/breakpoints
            unless all [point point/verified app/debug/destination app/debug/is-stopped] [
                restore-breakpoints
                reply sequence "The app cannot stop there."
                exit
            ]
            remove/key outstanding sequence
            move-on client request/1 'resume options
        ]
        'pending
    ]

    move: func [client request /local action options] [
        unless connection [return "Run the app first."]
        action: request/2
        either action = 'pause [
            if is-stopped [return "The app is already paused."]
        ] [
            unless is-stopped [return "Pause the app first."]
            if destination [return "The app is already running to a line."]
        ]
        options: commands/options-for skip request either action = 'run-to-line [4] [2]
        if all [options/timeout options/timeout < 0] [return "A timeout cannot be negative."]
        if action = 'run-to-line [return run-to client request options]
        move-on client request/1 action options
    ]

    move-on: closure [client number action options /local sequence stopped-at] [
        stopped-at: stop-number
        either action = 'pause [pause] [
            send switch action [
                resume ["continue"]
                step-over ["next"]
                step-into ["stepIn"]
                step-out ["stepOut"]
            ] make map! [threadId 1]
        ]
        sequence: asked
        if all [destination action = 'resume] [destination/3: sequence]
        put outstanding sequence reduce [client number]
        put waiting sequence func [body] [
            remove/key outstanding sequence
            if stopped-at = app/debug/stop-number [
                app/waits?: false
                if action <> 'pause [go-past-stop]
            ]
            statuses/await client number app options
        ]
        'pending
    ]

    pause: does [send "pause" make map! [threadId 1]]
    start-again: does [send "restart" make map! []]
    let-go: does [send "disconnect" make map! []]

    ask-calls: closure [action [any-function!]] [
        send/then "stackTrace" make map! [threadId 1] func [body] [action body/stackFrames]
    ]

    evaluate: func [source [string!] frame [integer!] action [any-function!]] [
        send/then "evaluate" make map! reduce ['expression source 'frameId frame 'context "repl"] :action
    ]
]
