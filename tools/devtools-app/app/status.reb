Rebol [title: "The status each client waits for"]

statuses: make object! [
    pending: copy []

    start-run: func [app] [
        clear app/output
        foreach client service/clients [remove/key client/positions app/folder]
        app/problems: copy []
        app/waits?: false
    ]

    unread: func [client app] [
        skip app/output any [select client/positions app/folder 0]
    ]

    answer: func [client app /local result] [
        result: reduce [
            'app-state copy app/state
            'output copy unread client app
            'load-problems copy/deep app/problems
        ]
        if app/saved [
            append result reduce ['seconds-since-save to integer! difference now/precise app/saved]
        ]
        put client/positions app/folder length? app/output
        result
    ]

    request: func [client message /local app options] [
        unless app: client/current-app [return "Open an app first."]
        options: commands/options-for skip message 2
        if all [options/timeout options/timeout < 0] [return "A timeout cannot be negative."]
        unless commands/find-job app/folder 'run [return answer client app]
        await client message/1 app options
        if app/debug/connection [check-files last pending]
        'pending
    ]

    await: func [client number app options /local waiter] [
        waiter: make object! [
            client: none number: none app: none until-output: none deadline: none checking?: false wanted: 0
        ]
        waiter/client: client
        waiter/number: number
        waiter/app: app
        waiter/until-output: options/until-output
        waiter/deadline: now/precise + to time! any [options/timeout 3]
        append pending waiter
    ]

    check-files: closure [waiter] [
        waiter/checking?: true
        waiter/app/debug/send/then "checkFiles" make map! [] func [body] [
            unless find/same pending waiter [exit]
            waiter/checking?: false
            waiter/wanted: any [body/run 0]
            checked waiter/app body
        ]
    ]

    checked: func [app body] [
        if all [body/run body/run < app/debug/run-number] [exit]
        if all [body/run body/hasBegun] [app/debug/run-number: body/run]
        app/problems: collect [
            foreach problem any [body/problems []] [keep/only reduce [problem]]
        ]
        if all [body/ending not empty? body/ending] [
            commands/set-state app reduce ['ended 'reason body/ending]
        ]
    ]

    poll: func [app /local expired] [
        foreach waiter copy pending [
            unless same? waiter/app app [continue]
            expired: now/precise >= waiter/deadline
            if all [
                app/debug/connection not expired
                any [waiter/checking? waiter/wanted > app/debug/run-number]
            ] [continue]
            if any [
                expired
                app/waits?
                find [paused ended failed] app/state/1
                all [waiter/until-output find/case unread waiter/client app waiter/until-output]
            ] [
                if app/state/1 = 'starting [commands/set-state app commands/run-state app/run-options 'running]
                remove find/same pending waiter
                service/answer waiter/client waiter/number answer waiter/client app
            ]
        ]
    ]
]
