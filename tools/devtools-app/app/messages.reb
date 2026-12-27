Rebol [title: "The messages between the dev tools' service and those that ask it"]

messages: make object! [
    version: 1

    ability: ['run | 'debug | 'code | 'use | 'test | 'package]
    abilities: [any ability]
    place: ['window | 'page | 'browser | 'android | 'ios]
    platform: ['linux | 'mac | 'windows | 'web | 'android | 'ios]
    platforms: [any platform]
    errors: ['uncaught | 'every | 'none]
    options-of-breakpoint: [any ['if string! | 'print string!]]
    until-when: ['until string! | 'wait integer!]

    state: [
        'idle
        | ['starting | 'running | 'waiting] 'in place any ['device string! | 'at url!]
        | 'stopped opt [file! integer!] 'by ['breakpoint | 'step | 'pause | 'error string! | 'start]
        | 'ended string!
        | 'failed string!
    ]
    problem: [string! opt [file! integer!]]
    value: [string! string! opt integer!]
    face: [word! any ['name word! | 'says string! | 'value string! | 'at pair! | 'size pair!]]
    window: [integer! string! 'size pair! opt 'front into [any [into face]]]
    counts: ['passed integer! 'failed integer! 'left-out integer!]

    nothing: []
    text: [string!]
    standing: [
        'state into state
        'printed string!
        'problems into [any [into problem]]
        opt ['saved integer!]
    ]
    windows: ['windows into [any [into window]] opt ['picture binary!]]

    requests: [
        folders     owner    [file!]
                             [into [any [into [file! opt ['app string!]]]]]
        new         package  [file! any ['title string! | 'id string! | 'for into platforms]]
                             [file!]
        open        run      [file!]
                             nothing
        close       run      nothing
                             nothing
        forget      owner    [file!]
                             nothing
        read        run      [file!]
                             text
        edit        owner    [file! opt integer!]
                             nothing
        set         owner    ['editor string! | 'java file!]
                             nothing
        end         owner    nothing
                             nothing

        run         run      [any ['in place | 'device string! | 'port integer! | 'errors errors | until-when]]
                             standing
        check       run      [any until-when]
                             standing
        restart     run      [any until-when]
                             standing
        stop        run      nothing
                             nothing

        break       debug    [file! integer! options-of-breakpoint]
                             ['stands integer! | 'kept integer!]
        clear       debug    [opt [file! opt integer!]]
                             nothing
        errors      debug    errors
                             nothing
        pause       debug    nothing
                             standing
        resume      debug    [any until-when]
                             standing
        step        debug    [['into | 'over | 'out] any until-when]
                             standing
        calls       debug    nothing
                             [into [any [into [integer! string! file! integer!]]]]
        values      debug    [integer!]
                             [into [any [into [string! into [any [into value]]]]]]
        inside      debug    [integer! | string! opt ['call integer!]]
                             [string! into [any [into value]]]

        change      code     [integer! string! string!]
                             text
        evaluate    code     [string! any ['call integer! | 'in ['app | 'session] | 'wait integer!]]
                             [string! 'type word! opt ['inside integer!] opt ['printed string!]]
        script      code     [[file! | string!] any ['give into [any ['read | 'write | 'clock | 'network]] | 'folder file! | 'wait integer!]]
                             ['ended string! 'printed string! 'wanted into [any string!]]
        help        code     [string!]
                             text
        dialect     code     [word! opt string!]
                             text
        match       code     [word! string! opt ['in ['app | 'session]]]
                             text

        see         use      [any ['window integer! | 'picture]]
                             windows
        use         use      [opt string! any ['wait integer!]]
                             windows

        test        test     [any ['file file! | 'name string! | 'in place | 'device string! | 'wait integer!]]
                             counts
        stop-tests  test     nothing
                             nothing

        package     package  [any ['for into platforms | 'service | 'wait integer!]]
                             [into [any [platform file!]]]
        release     owner    [any ['for into platforms | 'service | 'wait integer!]]
                             [into [any [platform file!]]]
        stop-package package nothing
                             nothing

        allow       owner    ['off | 'on into abilities]
                             nothing
    ]

    events: [
        service     [string! 'messages integer!]
        may         ['all | into abilities]
        apps        [into [any [into [file! string! opt 'running]]]]
        app         ['none | file! string! 'starts file! 'for into platforms]
        files       [into [any file!]]
        saved       [file!]
        problems    [into [any [into problem]]]
        missing     [into [any [word! string!]]]
        state       state
        printed     [string!]
        breakpoints [into [any [into [file! integer! ['stands | 'kept] options-of-breakpoint]]]]
        tests       ['started | counts]
        tested      [file! string! ['passed | 'failed string! opt integer!]]
        packaging   ['started | string! | 'ended]
        packaged    [platform file!]
        llm         ['off | 'on into abilities opt ['joined string!]]
        worked      [string! string!]
        refused     [string!]
        ending      [string!]
    ]

    read-message: func [
        "Returns the block a text holds, or none where it is anything else. Nothing in it is done."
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

    get-rule: func ["Returns a rule, which may be there by its name." rule [block! word!]] [
        either word? rule [get rule] [rule]
    ]

    judge-request: func [
        "Returns the ability a request needs, or a text that says what is wrong with it."
        message [block!]
        /local name kind
    ] [
        case [
            not parse message [integer! set name word! to end] ["a request is a number, a word and what it needs"]
            not kind: find-request name [ajoin ["there is no request " name]]
            not parse skip message 2 get-rule kind/3 [ajoin [name " is not asked for like that"]]
            true [kind/2]
        ]
    ]

    is-answer: func [
        "Says whether a message answers a request of this name."
        name [word!] message [block!]
        /local kind
    ] [
        kind: find-request name
        true? any [
            parse message [integer! 'failed string!]
            all [kind parse message [integer! 'done to end] parse skip message 2 get-rule kind/4]
        ]
    ]

    is-event: func ["Says whether a message tells of something that happened." message [block!] /local name kind] [
        true? all [
            parse message [set name word! to end]
            kind: find/skip events name 2
            parse next message get-rule kind/2
        ]
    ]
]
