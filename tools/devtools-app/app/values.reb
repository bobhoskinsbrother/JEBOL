Rebol [title: "The calls' words and the contents of their values"]

paused-values: make object! [
    next-reference: 0

    expire: func [adapter /local pending] [
        clear adapter/references
        foreach sequence keys-of adapter/outstanding [
            pending: select adapter/outstanding sequence
            if pending/3 = 'value [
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

    request: func [client message /local query adapter held frame] [
        adapter: client/current-app/debug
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
