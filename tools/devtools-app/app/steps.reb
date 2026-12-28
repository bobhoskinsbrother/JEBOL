Rebol [title: "Use the app through its own event loop"]

app-steps: make object! [
    request: func [client message /local adapter steps timeout] [
        unless client/current-app [return "Open an app first."]
        adapter: client/current-app/debug
        unless all [adapter/connection not adapter/is-stopped] [return "The app must be running to take steps."]
        timeout: any [select message 'timeout 30]
        if timeout < 0 [return "A timeout cannot be negative."]
        steps: either message/2 = 'repeat-steps [
            unless adapter/last-steps [return "There is nothing to repeat."]
            if adapter/steps-done? [return "Those steps were done in this run already."]
            adapter/last-steps
        ] [message/3]
        app-windows/request/perform client message steps timeout
    ]

    give: func [query] [
        unless query/resume? [app-windows/finish query "The app stopped before the steps began." exit]
        app-windows/evaluate query ajoin [
            app-windows/install " " app-windows/user "take-steps " mold query/steps " none"
        ] :begin
    ]

    begin: closure [query body] [
        query/resume?: false
        query/acting?: true
        app-windows/track query
        query/adapter/send/then "continue" make map! [threadId 1] func [body] [
            app-windows/forget query
            query/adapter/go-past-stop
            await-result query
        ]
    ]

    await-result: closure [query] [
        app-windows/track query
        query/adapter/send/then "awaitValue" make map! reduce [
            'expression ajoin [app-windows/user "news-after 0"]
        ] func [body] [
            app-windows/forget query
            completed query body
        ]
    ]

    completed: func [query body /local value results outcome] [
        value: attempt [transcode body/result]
        unless all [
            block? value single? value string? value/1
            results: messages/read-message value/1
            parse results [into ["steps" string! integer! integer!]]
        ] [app-windows/finish query "The app returned an invalid steps result." exit]
        outcome: results/1
        unless empty? outcome/2 [
            app-windows/finish query ajoin ["The steps failed at position " outcome/3 ": " outcome/2]
            exit
        ]
        query/adapter/last-steps: either query/adapter/steps-done? [
            ajoin [query/adapter/last-steps newline query/steps]
        ] [query/steps]
        query/adapter/steps-done?: true
        query/elapsed: outcome/4
        query/steps: none
        query/acting?: false
        app-windows/hold query
    ]
]
