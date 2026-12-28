Rebol [title: "The owner's choices for LLMs in each app"]

ai-settings: %.jebol/ai.json

llm-access: make object! [
    choices: copy []
    current: none
    printed: copy ""

    read-choice: func [folder /local file kept] [
        file: folder/:ai-settings
        unless exists? file [return none]
        unless file: app-files/resolve-file folder ai-settings [return 'blocked]
        kept: attempt [decode 'json read/string file]
        unless all [map? kept true? kept/on block? kept/allowed] [return 'blocked]
        collect [
            foreach name kept/allowed [
                if all [string? name find/case ["run" "debug" "code" "use" "test" "package"] name] [
                    keep to word! name
                ]
            ]
        ]
    ]

    permits: func [folder ability explicit? /local choice] [
        choice: read-choice folder
        any [all [not explicit? none? choice] all [block? choice find choice ability]]
    ]

    show-choice: func [client choice] [
        client/permissions: either block? choice [copy choice] [copy []]
        client/send reduce ['permissions copy client/permissions]
    ]

    event: func [app] [reduce ['llm-permissions any [app/access 'blocked]]]

    refresh: func [app /local choice] [
        choice: read-choice app/folder
        if strict-equal? app/access choice [exit]
        app/access: choice
        service/notify-clients app event app
        foreach client service/clients [
            unless all [same? client/current-app app client/permissions <> 'all] [continue]
            if client/llm? [show-choice client choice]
            if any [choice = 'blocked all [client/llm? not find client/permissions 'run]] [
                service/leave-current client
                client/send copy [current-app none]
            ]
        ]
    ]

    choose: func [client request /local app options] [
        unless app: client/current-app [return "Open an app first."]
        options: make map! reduce [
            'folder app/folder 'is-on request/2 = 'allow-llm
            'abilities collect [foreach ability any [request/3 []] [keep form ability]]
        ]
        append/only choices reduce [client request/1 app make-ai-words options]
        start-next
        'pending
    ]

    start-next: func [/local problem] [
        while [all [not current not empty? choices]] [
            current: take choices
            clear printed
            if error? problem: try [commands/launch ai-command current/4 true] [
                service/answer current/1 current/2 form problem
                current: none
            ]
        ]
    ]

    poll: does [
        unless current [exit]
        append printed ai-command/look
        unless ai-command/ended [exit]
        either zero? ai-command/ended [
            refresh current/3
            unless empty? printed [
                service/notify-clients current/3 reduce ['action-performed 'by "Owner" 'description copy printed]
            ]
            service/answer current/1 current/2 true
        ] [
            service/answer current/1 current/2 either empty? printed ["Cannot save LLM permissions."] [copy printed]
        ]
        current: none
        start-next
    ]

    stop: does [
        if current [ai-command/stop current: none]
        clear choices
    ]
]
