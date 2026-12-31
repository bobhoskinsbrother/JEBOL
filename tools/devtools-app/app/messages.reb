Rebol [title: "The messages between the dev tools' service and its clients"]

messages: make object! [
    version: 1

    ability: ['run | 'debug | 'code | 'use | 'test | 'package]
    abilities: [any ability]
    place: ['window | 'page | 'browser | 'android | 'ios]
    platform: ['linux | 'mac | 'windows | 'web | 'android | 'ios]
    platforms: [any platform]
    error-filter: ['uncaught | 'every | 'none]
    breakpoint-options: [any ['condition string! | 'message string!]]
    wait-options: ['until-output string! | 'timeout integer! | 'with-run]

    pause-reason: ['breakpoint | 'step | 'request | 'start | 'error string!]
    state: [
        'idle
        | ['starting | 'running | 'awaiting-browser] 'place place any ['device string! | 'address url!]
        | 'paused opt [file! integer!] 'reason pause-reason
        | 'ended 'reason string!
        | 'failed 'reason string!
    ]
    problem: [string! opt [file! integer!]]
    changed-file: [file! ['modified | 'created | 'deleted] opt ['added integer! 'removed integer!]]
    changed-lines: ['old-line integer! 'new-line integer! 'lines into [any [['unchanged | 'removed | 'added] string!]]]
    variable: [string! string! opt integer!]
    face: [word! any ['name word! | 'text string! | 'value string! | 'chosen string! | 'focused
        | 'position pair! | 'size pair!]]
    window: [integer! string! 'size pair! opt 'front into [any [into face]]]

    empty-answer: []
    text-answer: ['text string!]
    status-answer: [
        'app-state into state
        'output string!
        'load-problems into [any [into problem]]
        opt ['seconds-since-save integer!]
        opt ['run integer! 'owned logic!]
    ]
    windows-answer: [
        'windows into [any [into window]]
        opt ['picture binary!]
        opt ['text string!]
        opt ['elapsed-ms integer!]
    ]
    packages-answer: [into [any [platform file!]]]
    test-counts: ['passed integer! 'failed integer! 'skipped integer!]
    test-results: [test-counts opt ['time-ran-out string!] opt ['results into [any [into event-test]]]]
    event-test: [
        ['test-passed | 'test-failed] file! 'name string!
        opt ['reason string! opt ['line integer!]]
    ]
    packaging-options: [any ['platforms into platforms | 'as-service | 'timeout integer!]]

    requests: [
        list-dir          owner   [file!]
                                   [into [any [into [file! opt ['app string!]]]]]
        create-app        package  [file! any ['title string! | 'id string! | 'platforms into platforms]]
                                   [file!]
        open-app          run      [file!]
                                   empty-answer
        leave-app         run      empty-answer
                                   empty-answer
        forget-app        owner    [file!]
                                   empty-answer
        read-file         run      [file!]
                                   text-answer
        get-changes       run      [opt file! opt ['context integer!]]
                                   [into [any [into [file! into [any [into changed-lines]]]]]]
        start-session     owner    empty-answer
                                   empty-answer
        open-in-editor    owner   [file! opt integer!]
                                   empty-answer
        set-editor        owner    [string!]
                                   empty-answer
        set-java          owner    [file!]
                                   empty-answer
        stop-service      owner    empty-answer
                                   empty-answer

        run-app           run      [any ['place place | 'device string! | 'port integer! | 'pause-on-errors error-filter | 'or-join | wait-options]]
                                   status-answer
        get-app-status    run     [any wait-options]
                                   status-answer
        get-debug-port    owner   [file!]
                                   [integer!]
        register-run      owner   [file! integer! integer! place string!]
                                   empty-answer
        get-registered-run owner  [file!]
                                   [opt [integer! place string! logic!]]
        restart-app       run      [any wait-options]
                                   status-answer
        stop-app          run      [opt 'if-started]
                                   [opt 'left-running]

        set-breakpoint    debug    [file! integer! breakpoint-options]
                                   [['verified | 'pending] integer!]
        clear-breakpoints debug    [opt [file! opt integer!]]
                                   empty-answer
        pause-on-errors   debug    error-filter
                                   empty-answer
        pause             debug    [any wait-options]
                                   status-answer
        resume            debug    [any wait-options]
                                   status-answer
        run-to-line       debug    [file! integer! any wait-options]
                                   status-answer
        step-into         debug    [any wait-options]
                                   status-answer
        step-over         debug    [any wait-options]
                                   status-answer
        step-out          debug    [any wait-options]
                                   status-answer
        list-calls        debug    empty-answer
                                   [into [any [into [integer! string! file! integer!]]]]
        list-variables    debug    [integer! opt 'with-references]
                                   [into [any [into [string! into [any [into variable]] opt integer!]]]]
        inspect-value     debug    [integer! | string! opt ['call integer!]]
                                   ['value string! 'contents into [any [into variable]]]

        set-variable      code     [integer! string! string!]
                                   ['value string!]
        evaluate-code     code    [string! any ['call integer! | 'target ['app | 'session] | 'timeout integer!]]
                                   ['value string! 'type word! opt ['reference integer!] opt ['output string!]]
        run-script        code     [[file! | string!] any ['grant into [any ['read | 'write | 'clock | 'network]] | 'folder file! | 'timeout integer!]]
                                   ['outcome string! 'output string! 'service-requests into [any string!]]
        describe-word     code     [string!]
                                   text-answer
        describe-dialect  code     [word! opt string!]
                                   text-answer
        check-dialect     code     [word! string! opt ['target ['app | 'session]]]
                                   text-answer

        list-windows      use      [any ['window integer! | 'with-picture | 'with-text]]
                                   windows-answer
        perform-steps     use      [string! any ['timeout integer! | 'with-text]]
                                   windows-answer
        repeat-steps      use      [any ['timeout integer! | 'with-text]]
                                   windows-answer

        run-tests         test     [any ['file file! | 'name string! | 'place place | 'device string! | 'timeout integer! | 'with-results]]
                                   test-results
        stop-tests        test     empty-answer
                                   empty-answer

        check-package     package  empty-answer
                                   text-answer
        package-app       package  packaging-options
                                   packages-answer
        package-release   owner    packaging-options
                                   packages-answer
        stop-packaging    package  empty-answer
                                   empty-answer

        allow-llm         owner    [into abilities]
                                   empty-answer
        block-llm         owner    empty-answer
                                   empty-answer
    ]

    events: [
        service-version          ['release string! 'messages integer!]
        permissions              ['all | into abilities]
        recent-apps              [into [any [into [file! string! opt 'running]]]]
        current-app              ['none | file! 'title string! 'entry file! 'platforms into platforms]
        script-files             [into [any file!]]
        changed-files            ['since date! into [any [into changed-file]] | 'unavailable 'reason string!]
        load-problems            [into [any [into problem]]]
        missing-settings         [into [any [word! string!]]]
        breakpoints              [into [any [into [file! integer! ['verified | 'pending] breakpoint-options]]]]
        app-state                state
        llm-permissions          ['blocked | into abilities]

        file-saved               [file!]
        app-output-printed       [string!]
        tests-started            empty-answer
        test-passed              [file! 'name string!]
        test-failed              [file! 'name string! 'reason string! opt ['line integer!]]
        tests-finished           test-counts
        packaging-started        empty-answer
        packaging-output-printed [string!]
        package-created          [platform file!]
        packaging-finished       empty-answer
        llm-connected            ['name string!]
        llm-disconnected         ['name string!]
        action-performed         ['by string! 'description string!]
        message-rejected         ['reason string!]
        service-stopped          ['reason string!]
    ]

    read-message: func [
        "Returns the block a text holds, or none where it is anything else. Nothing in it is evaluated."
        text [string! binary!]
        /local found
    ] [
        found: attempt [transcode to binary! text]
        all [
            block? :found
            1 = length? found
            block? first found
            first found
        ]
    ]

    write-message: func ["Returns the text to send for a message." message [block!]] [mold/all/flat message]

    find-request: func [name [word!]] [find/skip requests name 4]

    resolve-rule: func ["Returns a rule given as itself or by its name." rule [block! word!]] [
        either word? rule [get rule] [rule]
    ]

    check-request: func [
        "Returns the ability a request needs, or a text with the reason it is rejected."
        message [block!]
        /local name request
    ] [
        case [
            not parse message [integer! set name word! to end] ["a request is a number, a name and its arguments"]
            not request: find-request name [ajoin ["there is no request " name]]
            not parse skip message 2 resolve-rule request/3 [ajoin [name " does not take these arguments"]]
            true [request/2]
        ]
    ]

    is-answer: func [
        "Says whether a message answers a request of this name."
        name [word!] message [block!]
        /local request
    ] [
        request: find-request name
        true? any [
            parse message [integer! 'failed 'reason string!]
            all [request parse message [integer! 'succeeded to end] parse skip message 2 resolve-rule request/4]
        ]
    ]

    is-event: func ["Says whether a message is an event." message [block!] /local name event] [
        true? all [
            parse message [set name word! to end]
            event: find/skip events name 2
            parse next message resolve-rule event/2
        ]
    ]
]
