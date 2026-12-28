Rebol [title: "The calls' words and the contents of their values"]

paused-values: make object! [
    reader: read/string %match.txt
    next-reference: 0

    expire: func [adapter /local pending] [
        clear adapter/references
        foreach sequence keys-of adapter/outstanding [
            pending: select adapter/outstanding sequence
            if find [value evaluation] pending/3 [
                if pending/3 = 'evaluation [adapter/evaluation/resume?: false]
                remove/key adapter/waiting sequence
                adapter/reply sequence "The app continued."
            ]
        ]
    ]

    remember: func [adapter reference value] [
        next-reference: next-reference + 1
        put adapter/references next-reference reduce [reference copy value]
        next-reference
    ]

    describe: func [adapter variables /local row] [
        collect [
            foreach part variables [
                row: reduce [part/name part/value]
                if part/variablesReference > 0 [
                    append row remember adapter part/variablesReference part/value
                ]
                keep/only row
            ]
        ]
    ]

    ask: closure [query command arguments action [any-function!] /local sequence] [
        sequence: query/adapter/asked + 1
        put query/adapter/outstanding sequence reduce [query/client query/number 'value]
        query/adapter/send/then command arguments func [body] [
            remove/key query/adapter/outstanding sequence
            action query body
        ]
    ]

    answer: func [query result] [service/answer query/client query/number result]

    show-contents: func [query reference value] [
        query/value: value
        either zero? reference [
            answer query reduce ['value value 'contents copy []]
        ] [
            ask query "variables" make map! reduce ['variablesReference reference] func [query body] [
                answer query reduce ['value query/value 'contents describe query/adapter body/variables]
            ]
        ]
    ]

    next-group: func [query /local scope] [
        unless scope: first query/scopes [answer query reduce [query/groups] exit]
        ask query "variables" make map! reduce ['variablesReference scope/variablesReference] func [
            query body /local scope group
        ] [
            scope: take query/scopes
            group: reduce [scope/name describe query/adapter body/variables]
            if query/with-references [
                append group remember query/adapter scope/variablesReference scope/name
            ]
            append/only query/groups group
            next-group query
        ]
    ]

    poll: func [instant /local adapter question] [
        foreach app app-files/opened [
            adapter: app/debug
            if all [question: adapter/evaluation instant >= question/deadline] [
                remove/key adapter/waiting question/sequence
                adapter/pause
                adapter/reply question/sequence "The code timed out."
            ]
        ]
    ]

    help-source: func [name /local literal] [
        literal: join "'" name
        ajoin [
            "help " name " either all [value? " literal " any-function? get " literal
            " same? get " literal " select lib " literal "] ['language] ['elsewhere]"
        ]
    ]

    describe-word: func [client message output origin /local codes] [
        codes: charset "0123456789;"
        parse output [any [remove [#"^[" "[" any codes "m"] | skip]]
        trim/head/tail output
        either origin = "language" [
            commands/submit client reduce [message/1 'compare-word message/3 output]
        ] [reduce ['text output]]
    ]

    evaluate: closure [client message adapter resume? /local timeout question source] [
        timeout: any [select message 'timeout 10]
        question: make object! [sequence: none deadline: none output: copy "" resume?: false]
        question/resume?: resume?
        question/sequence: adapter/asked + 1
        question/deadline: now/precise + to time! timeout
        adapter/evaluation: question
        put adapter/outstanding question/sequence reduce [client message/1 'evaluation]
        source: switch/default message/2 [
            describe-word [help-source message/3]
            check-dialect [ajoin [reader " '" message/3 " load/all " mold message/4]]
        ] [message/3]
        adapter/evaluate source any [select message 'call 1] func [body /local result] [
            if message/2 = 'check-dialect [
                adapter/reply question/sequence commands/submit client reduce [
                    message/1 'describe-match message/3 message/4 question/output
                ]
                exit
            ]
            if message/2 = 'describe-word [
                adapter/reply question/sequence describe-word client message question/output body/result
                exit
            ]
            result: reduce ['value body/result 'type to word! body/type]
            if all [adapter/app not question/resume? body/variablesReference > 0] [
                append result reduce ['reference remember adapter body/variablesReference body/result]
            ]
            append result reduce ['output question/output]
            adapter/reply question/sequence result
        ]
        'pending
    ]

    request: func [client message /local query adapter held frame] [
        adapter: client/current-app/debug
        if message/2 = 'describe-word [
            trim/head/tail message/3
            unless all [
                held: attempt [transcode message/3]
                single? held word? held/1 strict-equal? mold held/1 message/3
            ] [return "Give one word, such as append."]
        ]
        if all [message/2 = 'check-dialect not find [draw shape text layout effect] message/3] [
            return "Choose draw, shape, text, layout or effect."
        ]
        if find [evaluate-code describe-word check-dialect] message/2 [
            if 0 > any [select message 'timeout 10] [return "A timeout cannot be negative."]
            if 'session = any [select message 'target either adapter/is-stopped ['app] ['session]] [
                return questions/request client message
            ]
            if adapter/evaluation [return "The app is already evaluating code."]
            if adapter/window-read [return "The app is already describing its windows."]
            if all [adapter/connection adapter/is-stopped] [return evaluate client message adapter false]
            if (select message 'target) = 'app [return app-windows/request client message]
        ]
        unless all [adapter/connection adapter/is-stopped] [return "Pause the app first."]
        query: make object! [
            client: none number: none adapter: none scopes: none groups: copy []
            with-references: false value: none
        ]
        query/client: client
        query/number: message/1
        query/adapter: adapter
        if all [message/2 <> 'list-variables integer? message/3] [
            unless held: select adapter/references message/3 [return "This reference has expired."]
        ]
        switch message/2 [
            list-variables [
                query/with-references: message/4 = 'with-references
                ask query "scopes" make map! reduce ['frameId message/3] func [query body] [
                    query/scopes: body/scopes
                    next-group query
                ]
            ]
            inspect-value [
                either held [show-contents query held/1 held/2] [
                    frame: any [message/5 1]
                    ask query "evaluate" make map! reduce [
                        'expression message/3 'frameId frame 'context "watch"
                    ] func [query body] [show-contents query body/variablesReference body/result]
                ]
            ]
            set-variable [
                ask query "setVariable" make map! reduce [
                    'variablesReference held/1 'name message/4 'value message/5
                ] func [query body] [answer query reduce ['value body/value]]
            ]
        ]
        'pending
    ]
]
