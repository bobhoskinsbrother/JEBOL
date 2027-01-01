Rebol [title: "The status each client waits for"]

statuses: make object! [
    pending: copy []

    start-run: func [app] [
        app/debug/steps-done?: false
        clear app/output
        foreach client service/clients [remove/key client/positions app/folder]
        if any [zero? app/debug/run-number app/problems-run <> app/debug/run-number] [
            app/problems: copy []
            app/problems-run: none
        ]
        app/waits?: false
    ]

    unread: func [client app] [
        skip app/output any [select client/positions app/folder 0]
    ]

    answer: func [client app /with-run /local result job] [
        result: reduce [
            'app-state copy app/state
            'output copy unread client app
            'load-problems copy/deep app/problems
        ]
        if app/saved [
            append result reduce ['seconds-since-save to integer! difference now/precise app/saved]
        ]
        put client/positions app/folder length? app/output
        if with-run [
            job: commands/find-job app/folder 'run
            append result reduce ['run app/debug/run-number 'owned true? all [job commands/is-run-of job client]]
        ]
        result
    ]

    request: func [client message /local app options] [
        unless app: client/current-app [return "Open an app first."]
        options: commands/options-for skip message 2
        if all [options/timeout options/timeout < 0] [return "A timeout cannot be negative."]
        unless commands/find-job app/folder 'run [
            return either options/with-run [answer/with-run client app] [answer client app]
        ]
        await client message/1 app options
        if app/debug/connection [check-files last pending]
        'pending
    ]

    await: func [client number app options /local waiter] [
        waiter: make object! [
            client: none number: none app: none until-output: none deadline: none checking: none wanted: 0
            with-run?: false files-deadline: none
        ]
        waiter/client: client
        waiter/number: number
        waiter/app: app
        waiter/until-output: options/until-output
        waiter/with-run?: true? options/with-run
        waiter/deadline: now/precise + to time! any [options/timeout 3]
        append pending waiter
    ]

    forget: func [waiter /local at] [
        if at: find/same pending waiter [remove at]
        if waiter/checking [
            remove/key waiter/app/debug/waiting waiter/checking
            remove/key waiter/app/debug/outstanding waiter/checking
        ]
    ]

    check-files: closure [waiter] [
        waiter/files-deadline: max waiter/deadline now/precise + 0:00:05
        waiter/checking: waiter/app/debug/asked + 1
        put waiter/app/debug/outstanding waiter/checking reduce [waiter/client waiter/number 'files waiter]
        waiter/app/debug/send/then "checkFiles" make map! [] func [body] [
            remove/key waiter/app/debug/outstanding waiter/checking
            unless find/same pending waiter [exit]
            waiter/checking: none
            waiter/wanted: max waiter/wanted any [body/run 0]
            checked waiter/app body
        ]
    ]

    checked: func [app body] [
        if all [body/run body/run < app/debug/run-number] [exit]
        if all [body/run body/hasBegun] [
            app/debug/run-number: body/run
            if find [starting awaiting-browser] app/state/1 [
                commands/set-state app commands/run-state app/run-options 'running
            ]
        ]
        if all [select body 'opensAt not body/hasBegun] [
            commands/set-state app reduce [
                'awaiting-browser 'place any [app/run-options/place 'window] 'address to url! body/opensAt
            ]
        ]
        app/problems-run: body/run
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
            if all [app/debug/connection app/state/1 <> 'awaiting-browser any [waiter/checking waiter/wanted > app/debug/run-number]] [
                if now/precise >= waiter/files-deadline [
                    forget waiter
                    service/answer waiter/client waiter/number "The saved app is not ready yet."
                ]
                continue
            ]
            if any [
                expired
                app/waits?
                find [paused ended failed awaiting-browser] app/state/1
                all [waiter/until-output find/case unread waiter/client app waiter/until-output]
            ] [
                if app/state/1 = 'starting [commands/set-state app commands/run-state app/run-options 'running]
                forget waiter
                service/answer waiter/client waiter/number either waiter/with-run? [
                    answer/with-run waiter/client app
                ] [answer waiter/client app]
            ]
        ]
    ]
]
