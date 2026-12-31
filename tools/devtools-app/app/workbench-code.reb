Rebol [title: "The workbench's Code & debug page: the files, the source, the run and its output"]

lay-out-code: func [/local hand-off-text] [
    hand-off-text: either workbench/browser? ["Copy file path"] ["Open in my editor"]
    compose/deep [
        group [
            code-view: tab-bar ["Files"] do [either value = 1 [show-code-files] [show-changes]]
            fold-files: outline-button "Hide files" do [
                workbench/files-folded?: not workbench/files-folded?
                show-code-rails
            ]
            file-place: text "" options [size: 200x40]
            hand-off: group 1 [
                hand-off-source: outline-button (hand-off-text) do [
                    hand-off-file workbench/file workbench/line
                ]
                hand-off-change: outline-button (hand-off-text) do [
                    hand-off-file workbench/change-file none
                ]
            ]
        ]
        run-tools: group [
            pause: outline-button "Pause" do [ask-to-pause]
            go: button "Continue" do [go-on 'resume]
            over: outline-button "Step over" do [go-on 'step-over]
            into: outline-button "Step into" do [go-on 'step-into]
            out: outline-button "Step out" do [go-on 'step-out]
            run-to: outline-button "Run to line" do [run-to-chosen-line]
            again: outline-button "Restart" do [send-request [restart-app]]
            edit-breakpoint: outline-button "Breakpoint..." do [open-breakpoint-editor]
            fold-paused: outline-button "Hide variables" do [
                workbench/paused-folded?: not workbench/paused-folded?
                show-code-rails
            ]
            every-error: check "Stop at every error" do [
                send-request reduce ['pause-on-errors either value ['every] ['uncaught]]
            ]
        ]
        code-content: group [
            file-rail: group 1 [
                files: file-list do [choose-file value]
                changed-paths: file-list do [if value [show-change pick workbench/changed value]]
            ]
            editor: group 1 [
                source: source-list do [if value [click-line value]]
                change-lines: source-list
            ]
            paused-rail: group 1 [
                text "Calls"
                calls: call-list do [if value [choose-call value]]
                text "Variables"
                values: value-list do [choose-value value]
                group 2 [
                    new-value: short-field options [size: 162x40]
                    change: outline-button "Change" do [change-value]
                ]
            ]
        ]
        text "Output"
        output: output-list
        group 3 [
            text ">>" options [size: 20x40]
            source-typed: short-field do [evaluate-typed]
            evaluate: outline-button "Evaluate" do [evaluate-typed]
        ]
    ]
]

show-code-view: func [
    "Shows the files and the source, or the changes."
    number [integer!]
    /local names
] [
    set-face face-of 'code-view number
    names: pick [[files source hand-off-source] [changed-paths change-lines hand-off-change]] number
    show-only 'file-rail names
    show-only 'editor names
    show-only 'hand-off names
    name-shown-file
]

name-shown-file: func [/local name] [
    name: either workbench/change-file [workbench/change-file] [workbench/file]
    set-face face-of 'file-place either name [to-local-file name] [""]
]

show-code-files: does [
    workbench/change-file: none
    workbench/change-shown: none
    workbench/change-request: none
    show-code-view 1
]

show-code-rails: func [/local paused?] [
    paused?: not none? workbench/paused
    set-button-text 'fold-files either workbench/files-folded? ["Show files"] ["Hide files"]
    set-button-text 'fold-paused either workbench/paused-folded? ["Show variables"] ["Hide variables"]
    show-only 'code-content collect [
        unless workbench/files-folded? [keep 'file-rail]
        keep 'editor
        if all [paused? not workbench/paused-folded?] [keep 'paused-rail]
    ]
]

set-button-text: func [name [word!] text [string!]] [
    set-facet face-of name 'text-body text
    draw-face face-of name
]

choose-file: func [number [integer! none!]] [
    if number [show-file pick workbench/files number]
]

find-entry: does [
    either find workbench/files workbench/entry [workbench/entry] [first workbench/files]
]

show-file: closure [file [file! none!] /at line [integer!] /local sent] [
    unless file [
        workbench/file: workbench/line: workbench/source-request: none
        clear workbench/source
        clear workbench/source-rows
        show-list 'source []
        name-shown-file
        exit
    ]
    if file <> workbench/file [
        workbench/file: file
        workbench/line: none
        clear workbench/source
        clear workbench/source-rows
        show-list 'source []
    ]
    if at [workbench/line: line]
    name-shown-file
    sent: workbench/source-request: workbench/request-number + 1
    send-request/then reduce ['read-file file] func [answer] [
        if sent = workbench/source-request [show-file-text file answer/2]
    ]
]

show-file-text: func [file [file!] text [string!] /local at] [
    workbench/source: split replace/all text "^-" "    " #"^/"
    workbench/source-rows: colour-source workbench/source
    if at: find workbench/files file [choose-row 'files index? at]
    show-source
]

show-saved-files: does [
    workbench/files-changed?: false
    show-file either find workbench/files workbench/file [workbench/file] [find-entry]
]

digit-wide-space: #"^(2007)"

pad-number: func [number [integer!] /local text] [
    text: form number
    insert/dup text digit-wide-space 4 - length? text
    text
]

breakpoint-at: func [line] [
    foreach point workbench/breakpoints [
        if all [point/1 = workbench/file point/2 = line] [return point]
    ]
    none
]

mark-line: func [line [integer!] /local point] [
    point: breakpoint-at line
    case [
        not point ["  "]
        point/3 = 'pending ["○ "]
        point/4 ["◉ "]
        true ["● "]
    ]
]

show-source: func [/local line] [
    unless workbench/file [exit]
    show-list 'source collect [
        repeat line length? workbench/source-rows [
            keep/only append reduce [
                'mark mark-line line 'faint join pad-number line "  "
            ] workbench/source-rows/:line
        ]
    ]
    if all [workbench/line positive? workbench/line workbench/line <= length? workbench/source] [
        choose-row 'source workbench/line
    ]
]

click-line: func [line [integer!]] [
    workbench/line: line
    send-request reduce [either breakpoint-at line ['clear-breakpoints] ['set-breakpoint] workbench/file line]
]

hand-off-file: func [path [file! none!] line [integer! none!] /local request] [
    unless all [workbench/folder path] [exit]
    either workbench/browser? [
        copy-workbench-text form join workbench/folder path
    ] [
        request: reduce ['open-in-editor path]
        if all [line positive? line] [append request line]
        send-request request
    ]
]

start-run: func [/local request device port] [
    request: reduce ['run-app 'place workbench/place]
    if find [android ios] workbench/place [
        device: trim copy get-face face-of 'run-device
        unless empty? device [append request reduce ['device device]]
    ]
    if find [page browser] workbench/place [
        port: trim copy get-face face-of 'run-port
        unless empty? port [
            unless parse port [some digits] [tell-notice "Enter a port number." exit]
            append request reduce ['port to integer! port]
        ]
    ]
    tell-notice ""
    send-request request
]

stop-command: does [
    case [
        workbench/running? [send-request [stop-app]]
        workbench/packaging? [send-request [stop-packaging]]
    ]
]

show-app-state: func [message [block!] /local was-paused?] [
    was-paused?: not none? workbench/paused
    workbench/running?: not none? find [starting running paused awaiting-browser] message/2
    workbench/attached?: all [workbench/running? message/2 <> 'starting]
    workbench/paused: if message/2 = 'paused [message]
    if all [was-paused? not workbench/paused] [forget-stop]
    show-run-controls
    switch message/2 [
        idle [tell-state "Not running" 'idle]
        starting [tell-state "Starting" 'good]
        running [tell-state "Running" 'good]
        awaiting-browser [tell-state "Open its page in a browser" 'busy]
        ended [tell-state message/4 'idle]
        failed [tell-state join "Failed: " find-why message/4 'bad]
        paused [unless workbench/opening? [show-pause message]]
    ]
]

find-why: func ["The error in what a failed run printed, or its last line." printed [string!] /local why] [
    why: "the output says why"
    foreach line split strip-escapes copy printed newline [
        line: trim copy line
        if find/match line "** " [return skip line 3]
        unless empty? line [why: line]
    ]
    why
]

evaluate-typed: func [/local source] [
    source: copy get-face face-of 'source-typed
    if empty? source [exit]
    unless workbench/attached? [tell-notice "Run the app first." exit]
    say-line join ">> " source
    send-request/then reduce ['evaluate-code source 'target 'app 'call any [workbench/call 1]] func [answer] [
        if select answer 'output [say select answer 'output]
        say-line join "== " answer/2
        if workbench/call [show-values workbench/call]
    ]
    set-face face-of 'source-typed ""
]
