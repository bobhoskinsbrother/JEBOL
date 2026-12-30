Rebol [title: "One service request from the terminal"]

secure (compose/deep [file [allow read] (system/options/data) allow])

do %messages.reb
do %tools.reb
do %owner-link.reb

terminal: make object! [
    machine-folders: [list-dir create-app open-app forget-app set-java get-debug-port register-run get-registered-run]
    script-files: [read-file get-changes open-in-editor set-breakpoint clear-breakpoints run-to-line]
    global-requests: [list-dir create-app open-app leave-app forget-app set-java set-editor stop-service
        get-debug-port register-run get-registered-run]
    text-arguments: [title id device until-output condition message name]

    read-value: func [text /local values] [
        if all [values: attempt [transcode text] single? values] [return first values]
        text
    ]

    as-file: func [text /local value] [
        value: read-value text
        either file? :value [value] [to-rebol-file text]
    ]

    argument: func [name index previous text folder /local path value] [
        case [
            all [index = 1 find machine-folders name] [
                path: as-file text
                clean-path either find/match path %/ [path] [join folder path]
            ]
            all [index = 1 find script-files name] [as-file text]
            all [index = 1 find [set-editor evaluate-code describe-word perform-steps] name] [text]
            all [index = 1 name = 'run-script] [
                value: read-value text
                either file? :value [value] [text]
            ]
            all [index = 1 name = 'inspect-value] [
                value: read-value text
                either integer? :value [value] [text]
            ]
            all [index = 2 find [describe-dialect check-dialect] name] [text]
            all [index = 5 name = 'register-run] [text]
            all [index > 1 name = 'set-variable] [text]
            find [file folder] previous [as-file text]
            find text-arguments previous [text]
            true [read-value text]
        ]
    ]

    make-request: func [name arguments folder /local result at previous each value] [
        result: reduce [2 name]
        previous: none
        at: 0
        foreach each arguments [
            at: at + 1
            value: argument name at previous each folder
            append/only result :value
            previous: :value
        ]
        result
    ]

    await: func [kind patience /local deadline message] [
        deadline: now/precise + to time! patience
        forever [
            while [not empty? owner-link/heard] [
                message: take owner-link/heard
                if message/1 = kind [return message]
            ]
            if any [owner-link/lost? now/precise >= deadline] [return none]
            wait [owner-link/socket 0.05]
        ]
    ]

    ask: func [request /local longest timeout answer] [
        unless owner-link/send request [return reduce [request/1 'failed 'reason "The service is disconnected."]]
        timeout: select request 'timeout
        longest: either integer? timeout [max 30 timeout + 25] [either find [package-app package-release] request/2 [625] [145]]
        answer: await request/1 longest
        any [
            all [answer messages/is-answer request/2 answer answer]
            reduce [request/1 'failed 'reason "The service did not give a usable answer."]
        ]
    ]

    send: func [request folder /local opened chosen recent] [
        if string? opened: owner-link/connect [return reduce [request/1 'failed 'reason opened]]
        unless find global-requests request/2 [
            chosen: either exists? folder/app.reb [folder] [
                recent: await 'recent-apps 5
                all [recent not empty? recent/2 recent/2/1/1]
            ]
            if chosen [
                opened: ask reduce [1 'open-app chosen]
                if opened/2 = 'failed [return reduce [request/1 'failed 'reason opened/4]]
            ]
        ]
        ask request
    ]

    show: func [answer rebol?] [
        either rebol? [print messages/write-message answer] [
            case [
                answer/2 = 'failed [print answer/4]
                answer/3 = 'text [print answer/4]
                tail? skip answer 2 [print "Succeeded."]
                true [print mold/only skip answer 2]
            ]
        ]
    ]
]

given: system/options/args
folder: dirize to-rebol-file given/1
request: terminal/make-request to word! given/3 skip given 3 folder
ability: messages/check-request request
answer: either string? ability [reduce [request/1 'failed 'reason ability]] [terminal/send request folder]
terminal/show answer given/2 = "rebol"
owner-link/disconnect
quit/return either answer/2 = 'succeeded [0] [1]
