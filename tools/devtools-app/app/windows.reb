Rebol [title: "Read a window description from the app through its debugger"]

app-windows: make object! [
    library: "system/contexts/lib/"
    user: "system/options/app-user/"
    install: ajoin [
        library "do " library "bind " library "load/all "
        mold read/string %app-user.reb " system/contexts/lib none"
    ]

    track: func [query] [
        query/sequence: query/adapter/asked + 1
        put query/adapter/outstanding query/sequence reduce [query/client query/number 'windows query]
    ]

    forget: func [query] [
        remove/key query/adapter/outstanding query/sequence
        remove/key query/adapter/waiting query/sequence
    ]

    finish: func [query result] [
        forget query
        query/adapter/window-read: none
        if all [query/resume? query/adapter/connection query/adapter/is-stopped] [
            if block? result [
                resume/answer query/adapter query/adapter/stop-number query result
                exit
            ]
            resume query/adapter query/adapter/stop-number
        ]
        service/answer query/client query/number result
    ]

    resume: closure [adapter stop /answer query result /local sequence] [
        if answer [
            sequence: adapter/asked + 1
            put adapter/outstanding sequence reduce [query/client query/number]
        ]
        adapter/send/then "continue" make map! [threadId 1] func [body] [
            if all [adapter/is-stopped adapter/stop-number = stop] [adapter/go-past-stop]
            if answer [adapter/reply sequence result]
        ]
    ]

    poll: func [instant /local query] [
        foreach app app-files/opened [
            if query: app/debug/window-read [
                case [
                    all [query/until instant >= query/until] [finish query "The steps timed out."]
                    all [query/waiting? instant >= query/deadline] [
                        finish query "The app did not pause within 10 seconds."
                    ]
                ]
            ]
        ]
    ]

    cancel: func [query] [
        if query [
            query/resume?: false
            finish query "The app continued."
        ]
    ]

    at-stop: func [query reason] [
        if query/acting? [finish query "The app stopped before the steps finished." return false]
        unless query/waiting? [cancel query return false]
        forget query
        query/waiting?: false
        query/resume?: reason = "pause"
        case [
            query/question [
                query/adapter/window-read: none
                paused-values/evaluate query/client query/question query/adapter query/resume?
            ]
            query/steps [app-steps/give query]
            true [describe query]
        ]
        query/resume?
    ]

    evaluate: closure [query source action [any-function!]] [
        track query
        query/adapter/evaluate source 1 func [body] [
            forget query
            action query body
        ]
    ]

    refuse: func [query] [finish query "The app returned an invalid window description."]

    read-part: func [query /local offset answer] [
        offset: length? query/text
        if offset = query/size [
            answer: messages/read-message query/text
            unless all [answer parse answer messages/windows-answer] [refuse query exit]
            if all [query/text? query/elapsed] [repend answer ['elapsed-ms query/elapsed]]
            finish query answer
            exit
        ]
        evaluate query ajoin [user "say-part " offset " 4000"] func [query body /local part] [
            part: attempt [transcode body/result]
            unless all [
                block? part single? part string? part/1 not empty? part/1
                query/size >= ((length? query/text) + length? part/1)
            ] [refuse query exit]
            append query/text part/1
            read-part query
        ]
    ]

    describe: func [query] [
        evaluate query ajoin [
            install " " user "say " library "mold/flat " user "windows-with-text "
            mold query/window " " mold query/picture? " " mold query/text?
        ] func [query body /local length] [
            length: attempt [transcode body/result]
            unless all [block? length single? length integer? length/1 positive? length/1] [refuse query exit]
            query/size: length/1
            read-part query
        ]
    ]

    hold: func [query] [
        query/waiting?: true
        query/deadline: now/precise + 0:00:10
        track query
        query/adapter/pause
    ]

    request: func [client message /perform steps timeout /local adapter query number] [
        unless client/current-app [return "Open an app first."]
        adapter: client/current-app/debug
        unless adapter/connection [return "The app is not running."]
        if adapter/window-read [return "The app is already describing its windows."]
        if adapter/evaluation [return "The app is already evaluating code."]
        number: select message 'window
        if all [number number < 1] [return "No such window."]
        query: make object! [
            client: none number: none adapter: none text: copy "" size: 0 sequence: none
            waiting?: false resume?: false window: none picture?: false text?: false elapsed: none
            deadline: none question: none
            steps: none acting?: false until: none
        ]
        query/client: client
        query/number: message/1
        query/adapter: adapter
        query/window: number
        query/picture?: not none? find message 'with-picture
        query/text?: not none? find message 'with-text
        if message/2 = 'evaluate-code [query/question: message]
        if perform [
            query/steps: steps
            query/until: now/precise + to time! timeout
        ]
        adapter/window-read: query
        either adapter/is-stopped [describe query] [hold query]
        'pending
    ]
]
