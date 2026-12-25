Rebol [title: "The app's tests, as the window lists them"]

results-file: own-folder/devtools-tests/results.json

testing: make object! [
    printed: copy ""
    outcomes: copy []
    is-wanted-again: false
]

start-tests: does [
    unless has-app [exit]
    if tests-command/is-running [
        testing/is-wanted-again: true
        exit
    ]
    unless has-tools [exit]
    if exists? results-file [delete results-file]
    clear testing/printed
    clear testing/outcomes
    tests-command/start workbench/java workbench/tools make-test-words make map! reduce [
        'folder workbench/folder
        'results results-file
        'place either debugger/connection ['window] [chosen-place]
        'device either debugger/connection [none] [get-face face-of 'device]
    ]
    show-list 'test-list copy ["Running the tests"]
]

stop-tests: does [
    if tests-command/is-running [
        testing/is-wanted-again: false
        tests-command/stop
        show-list 'test-list copy ["Stopped"]
    ]
]

look-at-tests: does [
    unless tests-command/is-running [exit]
    append testing/printed tests-command/look
    unless tests-command/ended [exit]
    show-results
    if testing/is-wanted-again [
        testing/is-wanted-again: false
        start-tests
    ]
]

show-results: func [/local result] [
    result: attempt [decode 'json read/string results-file]
    unless result [
        show-list 'test-list split trim strip-escapes copy testing/printed #"^/"
        exit
    ]
    append testing/outcomes result/tests
    show-list 'test-list collect [
        keep ajoin [
            result/passed " passed, " result/failed " failed"
            either empty? result/notRun [""] [ajoin [", " length? result/notRun " not run"]]
        ]
        foreach test testing/outcomes [keep describe-test test]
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
