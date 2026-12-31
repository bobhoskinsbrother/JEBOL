Rebol [title: "The service's commands"]

commands: make object! [
    active: copy []
    sequence: 0
    time-to-report-tests: 0:00:20
    java: none
    tools: none

    find-job: func [folder kind] [
        foreach job active [
            if all [job/kind = kind strict-equal? job/target folder] [return job]
        ]
        none
    ]

    send-state: func [client app] [
        if app/state/1 <> 'idle [
            client/send head insert copy/deep app/state 'app-state
            unless empty? app/output [client/send reduce ['app-output-printed copy app/output]]
        ]
        if find-job app/folder 'package [client/send copy [packaging-started]]
        if find-job app/folder 'test [client/send copy [tests-started]]
    ]

    launch: func [job words] [
        unless java [java: find-java]
        unless tools [tools: find-tools none]
        unless java [cause-error 'user 'message "Choose a JDK first."]
        unless tools [cause-error 'user 'message "Cannot find jebol-devtools.jar."]
        job/start java tools words
    ]

    options-for: func [args /local options key] [
        options: make map! []
        while [not tail? args] [
            key: first args
            args: next args
            case [
                key = 'as-service [options/service: true]
                find [or-join with-run with-results if-started] key [put options key true]
                true [
                    put options key first args
                    args: next args
                ]
            ]
        ]
        options
    ]

    words-for: func [job options /local asked] [
        asked: copy options
        asked/folder: job/target
        asked/platforms: collect [
            foreach platform any [options/platforms []] [keep join "--" form platform]
        ]
        switch job/kind [
            description [
                if options/reading [
                    job/folder: dirize own-folder/(job/name)
                    make-dir/deep job/folder
                    write job/file-named %source.txt options/source
                    write job/file-named %reading.txt options/reading
                    append options/words to-local-file job/folder
                ]
                options/words
            ]
            new [make-new-words asked]
            run [
                asked/debugged: true
                if asked/port [asked/port: form asked/port]
                make-run-words asked
            ]
            package [make-package-words asked]
            test [
                asked/results: job/results
                make-test-words asked
            ]
        ]
    ]

    set-state: func [app state] [
        app/state: state
        service/notify-clients app head insert copy state 'app-state
    ]

    run-state: func [options state /local result] [
        result: reduce [state 'place any [options/place 'window]]
        if options/device [append result reduce ['device options/device]]
        if options/address [append result reduce ['address options/address]]
        result
    ]

    register-run: func [request /local app port pid job problem kept] [
        port: request/4
        pid: request/5
        unless all [port > 0 port <= 65535 pid > 0] [return "Choose a live process and debugger port."]
        app: app-files/open-folder request/3
        if string? app [return app]
        if find-job app/folder 'run [return "The app is already running."]
        kept: app-files/update-history app/folder true
        if string? kept [return kept]
        job: make object! [
            kind: 'run target: none app: none client: none ended: none
            number: none external?: true process: none address: none
        ]
        job/target: app/folder
        job/app: app
        job/process: pid
        job/address: request/7
        if error? problem: try [app/debug/connect port] [return form problem]
        append/only active job
        app/run-options: make map! reduce ['place request/6]
        if all [request/6 = 'page not empty? job/address] [app/run-options/address: to url! job/address]
        app/debug/run-number: 0
        statuses/start-run app
        set-state app run-state app/run-options 'starting
        service/notify-clients none app-files/recent-apps
        true
    ]

    registered-run: func [folder /local job] [
        folder: attempt [dirize to-real-file folder]
        job: all [folder find-job folder 'run]
        either all [job job/app/debug/listen-port] [
            reduce [job/app/debug/listen-port any [job/app/run-options/place 'window]
                form any [either job/external? [job/address] [select job/app/state 'address] ""] job/external?]
        ] [[]]
    ]

    is-run-of: func [{True for the client that ran it, and for an LLM when the LLM that ran it has gone.} job client] [
        true? any [
            same? job/client client
            all [job/client job/client/llm? client/llm? not find/same service/clients job/client]
        ]
    ]

    lost-run: func [app /local job] [
        job: find-job app/folder 'run
        if all [job job/external?] [finish job "Debugger disconnected."]
    ]

    debug-output: func [app text /local job] [
        job: find-job app/folder 'run
        if all [job job/external?] [
            append app/output text
            service/notify-clients app reduce ['app-output-printed text]
        ]
    ]

    submit: func [client request /local app target kind options previous job words problem waiter] [
        app: client/current-app
        either request/2 = 'create-app [
            target: dirize clean-path request/3
            kind: 'new
            options: options-for skip request 3
        ] [
            unless app [return "Open an app first."]
            target: app/folder
            options: switch/default request/2 [
                describe-dialect [
                    make map! reduce ['timeout 90 'words collect [foreach word next request [keep form word]]]
                ]
                compare-word [
                    make map! reduce ['timeout 10 'words reduce ["compare-word" request/3] 'help request/4]
                ]
                describe-match [
                    make map! reduce [
                        'timeout 10 'words reduce ["describe-match" form request/3]
                        'source request/4 'reading request/5
                    ]
                ]
                check-package [
                    make map! reduce ['timeout 10 'words reduce ["package" "--check" to-local-file target]]
                ]
            ] [options-for skip request 2]
            kind: switch request/2 [
                describe-dialect compare-word describe-match check-package ['description]
                run-app restart-app stop-app ['run]
                run-tests stop-tests ['test]
                package-app package-release stop-packaging ['package]
            ]
        ]
        if all [options/timeout options/timeout < 0] [return "A timeout cannot be negative."]
        previous: all [kind <> 'description find-job target kind]
        if all [previous request/2 = 'run-app options/or-join] [
            if all [options/place options/place <> any [app/run-options/place 'window]] [
                return "The app is already running in a different place."
            ]
            return statuses/request client request
        ]
        if all [previous request/2 = 'stop-app options/if-started not is-run-of previous client] [
            return [left-running]
        ]
        if find [stop-app stop-tests stop-packaging] request/2 [
            if previous [cancel previous "Stopped"]
            return true
        ]
        either request/2 = 'restart-app [
            unless app/run-options [return "Run the app first."]
            if all [previous previous/external?] [
                statuses/await client request/1 app options
                waiter: last statuses/pending
                waiter/wanted: app/debug/run-number + 1
                app/debug/send "restart" make map! []
                statuses/check-files waiter
                return 'pending
            ]
            options: make map! append to block! app/run-options to block! options
            if previous [cancel previous "Restarted"]
        ] [
            if previous [
                return switch kind [
                    package ["Packaging is already running."]
                    run ["The app is already running."]
                    test ["The tests are already running."]
                    new ["This app is already being created."]
                ]
            ]
        ]
        if request/2 = 'package-release [options/release: true]
        if all [kind = 'test options/file not app-files/resolve-file target options/file] [
            return "Choose a test file inside the app."
        ]
        sequence: sequence + 1
        job: make jar-command [
            target: none kind: none app: none client: none number: none
            options: none deadline: none results: none
            printed: copy "" packages: copy [] attached?: false external?: false
        ]
        job/name: to file! ajoin ["devtools-" kind "-" sequence]
        job/target: target
        job/kind: kind
        job/app: app
        job/client: client
        job/number: request/1
        job/options: options
        job/results: join dirize join own-folder job/name %results.json
        if all [options/timeout kind <> 'run] [
            job/deadline: now/precise + to time! options/timeout
            if kind = 'test [job/deadline: job/deadline + time-to-report-tests]
        ]
        if error? problem: try [
            if all [kind = 'test exists? job/results] [delete job/results]
            words: words-for job options
            launch job words
        ] [return form problem]
        append active job
        switch kind [
            run [
                if options/pause-on-errors [app/debug/error-filter: options/pause-on-errors]
                app/run-options: copy options
                remove/key app/run-options 'timeout
                remove/key app/run-options 'until-output
                remove/key app/run-options 'pause-on-errors
                app/debug/run-number: 0
                statuses/start-run app
                statuses/await client request/1 app options
                set-state app run-state options 'starting
                service/notify-clients app reduce ['app-output-printed join write-command-line words newline]
            ]
            package [
                service/notify-clients app [packaging-started]
                service/notify-clients app reduce ['packaging-output-printed join write-command-line words newline]
            ]
            test [service/notify-clients app [tests-started]]
        ]
        'pending
    ]

    reply: func [job result] [
        if job/number [
            service/answer job/client job/number result
            job/number: none
        ]
    ]

    report-tests: func [job /local report event totals results] [
        report: attempt [decode 'json read/string job/results]
        unless report [return any [all [not empty? job/printed job/printed] "No test report was written."]]
        results: copy []
        foreach test report/tests [
            event: reduce [either test/passed ['test-passed] ['test-failed] to-rebol-file test/file 'name test/name]
            unless test/passed [
                append event reduce ['reason test/why]
                if test/line [append event reduce ['line test/line]]
            ]
            service/notify-clients job/app event
            if job/options/with-results [append/only results event]
        ]
        totals: reduce ['passed report/passed 'failed report/failed 'skipped length? report/notRun]
        service/notify-clients job/app head insert copy totals 'tests-finished
        if report/timeRanOut [repend totals ['time-ran-out report/timeRanOut]]
        if job/options/with-results [repend totals ['results results]]
        totals
    ]

    report-package: func [job line /local path platform] [
        unless parse line ["made " opt "the site in " copy path to end] [exit]
        path: to-rebol-file path
        unless find/match/case path job/target [exit]
        path: copy skip path length? job/target
        platform: third split form path "/"
        unless platform [exit]
        if platform = "macos" [platform: "mac"]
        unless find ["linux" "mac" "windows" "web" "android" "ios"] platform [exit]
        platform: to word! platform
        append job/packages reduce [platform path]
        service/notify-clients job/app reduce ['package-created platform path]
    ]

    output: func [job text /local port] [
        append job/printed text
        switch job/kind [
            new [
                if find/same service/clients job/client [job/client/send reduce ['app-output-printed text]]
            ]
            run [
                append job/app/output text
                if all [
                    not job/attached?
                    parse job/printed [thru "Debugging at 127.0.0.1:" copy port some digits ["." | newline | cr] to end]
                ] [
                    job/attached?: true
                    job/app/debug/connect to integer! port
                ]
                service/notify-clients job/app reduce ['app-output-printed text]
            ]
            package [
                service/notify-clients job/app reduce ['packaging-output-printed text]
                foreach line split text newline [report-package job line]
            ]
        ]
    ]

    finish: func [job reason /local result] [
        remove find/same active job
        switch job/kind [
            run [
                job/app/debug/lose
                set-state job/app reduce [either integer? job/ended [either zero? job/ended ['ended] ['failed]] ['ended]
                    'reason any [reason "Done"]]
                statuses/poll job/app
            ]
            new [reply job any [reason reduce [job/target]]]
            description [
                if job/options/reading [
                    delete job/file-named %source.txt
                    delete job/file-named %reading.txt
                ]
                result: trim/tail job/printed
                if job/options/help [result: ajoin [job/options/help newline newline result]]
                reply job any [reason reduce ['text result]]
            ]
            test [
                result: either integer? job/ended [report-tests job] [reason]
                if string? result [
                    service/notify-clients job/app [tests-finished passed 0 failed 0 skipped 0]
                ]
                reply job result
            ]
            package [
                service/notify-clients job/app [packaging-finished]
                reply job any [reason reduce [job/packages]]
            ]
        ]
    ]

    cancel: func [job reason] [
        either job/external? [end-process job/process] [job/stop]
        finish job reason
    ]

    say-time-ran-out: func [job /local given] [
        given: ajoin [" the " job/options/timeout " seconds "]
        ajoin switch/default job/kind [
            test [["The tests were stopped, because" given "they were given ran out. That says nothing of whether they pass."]]
            package [["Packaging was stopped, because" given "it was given ran out."]]
        ] [["It was stopped, because" given "it was given ran out."]]
    ]

    stop-all: does [
        foreach job copy active [
            either job/external? [finish job "Service stopped"] [cancel job "Stopped"]
        ]
    ]

    poll: func [/local text expired] [
        llm-access/poll
        app-windows/poll now/precise
        paused-values/poll now/precise
        questions/poll now/precise
        confined/poll now/precise
        foreach job copy active [
            if job/external? [statuses/poll job/app continue]
            text: job/look
            unless empty? text [output job text]
            expired: all [job/deadline now/precise >= job/deadline]
            case [
                job/ended [
                    finish job either job/ended = 0 [none] [
                        either empty? job/printed ["Command failed."] [job/printed]
                    ]
                ]
                job/kind = 'run [statuses/poll job/app]
                expired [cancel job say-time-ran-out job]
            ]
        ]
    ]
]
