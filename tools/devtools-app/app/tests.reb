Rebol [title: "The app's tests, as the window lists them"]

testing: make object! [
    running?: false
    outcomes: copy []
    is-wanted-again: false
]

start-tests: func [/local request device] [
    unless has-app [exit]
    if testing/running? [testing/is-wanted-again: true exit]
    request: reduce ['run-tests 'place either debugger/connection ['window] [chosen-place]]
    device: trim copy get-face face-of 'device
    unless any [debugger/connection empty? device] [append request reduce ['device device]]
    send-command request
]

stop-tests: does [
    testing/is-wanted-again: false
    if testing/running? [send-command [stop-tests]]
]

finish-tests: func [reason] [
    testing/running?: false
    if reason [show-list 'test-list split trim strip-escapes copy reason #"^/"]
    if testing/is-wanted-again [
        testing/is-wanted-again: false
        start-tests
    ]
]

show-test-event: func [event /local result] [
    switch event/1 [
        tests-started [
            testing/running?: true
            clear testing/outcomes
            show-list 'test-list copy ["Running the tests"]
        ]
        test-passed test-failed [
            result: make map! reduce ['file form event/2 'name event/4 'passed event/1 = 'test-passed]
            unless result/passed [
                result/why: event/6
                result/line: event/8
            ]
            append testing/outcomes result
        ]
        tests-finished [
            testing/running?: false
            show-list 'test-list collect [
                keep ajoin [
                    event/3 " passed, " event/5 " failed"
                    either zero? event/7 [""] [ajoin [", " event/7 " not run"]]
                ]
                foreach test testing/outcomes [keep describe-test test]
            ]
        ]
    ]
]

describe-test: func [test [map!]] [
    either test/passed [
        ajoin ["passed  " test/file "  " test/name]
    ] [
        ajoin [
            "FAILED  " test/file
            either test/line [join ":" test/line] [""]
            "  " test/name ": " first split test/why #"^/"
        ]
    ]
]

choose-test: func [row [integer!] /local test file] [
    unless test: pick testing/outcomes row - 1 [exit]
    file: to-rebol-file test/file
    unless find workbench/files file [exit]
    show-file file
    workbench/line: test/line
    show-source
]
