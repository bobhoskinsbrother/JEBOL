Rebol [title: "Code and debugging in the service-backed workbench"]

lay-out-workbench-code: does [
    [
        group 1 [
            code-changes: group 1 [
                group [] options [size: 0x0 min-size: 0x0 max-size: 0x0]
            ] options [size: 160x44 min-size: 0x0 max-size: 160x44]
            code-content: group 1 [
                group 1 [
                    group [
                        hand-off-source: toggle "Open in my editor" do [
                            set-face face false hand-off-file workbench/file workbench/line
                        ]
                        pause: toggle "Pause" do [set-face face false ask-to-pause]
                        again: toggle "Restart" do [set-face face false send-command [restart-app]]
                        every-error: check "Stop at every error" do [choose-errors]
                    ]
                    group 2 [
                        group 1 [
                            group 2 [
                                files: code-file-list do [choose-file value]
                                source: code-source-list do [if value [click-line value]]
                            ]
                            group [
                                label "Stop only if" condition: field options [size: 126x38]
                                label "Or print" message: field options [size: 126x38]
                                describe: toggle "Set" do [set-face face false describe-line]
                            ]
                        ]
                        pause-tools: group 1 [group []]
                    ]
                ]
            ]
            text "Output"
            output: output-list
        ]
    ]
]

lay-out-paused-tools: func [/local step-size] [
    step-size: [size: 42x38 min-size: 42x38 max-size: 42x38]
    compose/deep [
        group 1 [
            group [
                go: toggle "▶" options [(step-size)] do [set-face face false go-on 'resume]
                over: toggle "↷" options [(step-size)] do [set-face face false go-on 'step-over]
                into: toggle "↓" options [(step-size)] do [set-face face false go-on 'step-into]
                out: toggle "↑" options [(step-size)] do [set-face face false go-on 'step-out]
                run-to: toggle "⇥" options [(step-size)] do [set-face face false run-to-chosen-line]
            ]
            label "Calls" options [size: 225x27 max-size: 225x27]
            calls: paused-list do [if value [choose-call value]]
            label "Variables" options [size: 225x27 max-size: 225x27]
            values: paused-list do [choose-value value]
            group [
                new-value: field options [size: 125x38]
                change: toggle "Change" do [set-face face false change-value]
            ]
            group [
                source-typed: field options [size: 125x38] do [evaluate-typed]
                evaluate: toggle "Evaluate" do [set-face face false evaluate-typed]
            ]
        ]
    ]
]

show-pause-tools: func [paused?] [
    mount-workbench-panel 'pause-tools either paused? [workbench/parts/paused-tools] [workbench/parts/no-pause-tools]
]

show-workbench-pause: closure [message [block!] /local file line] [
    show-code-files
    show-workbench-page 'code
    show-pause-tools true
    sharing/held-since: none
    sharing/is-pause-wanted: false
    sharing/is-stop-shown: true
    either file? message/3 [
        file: message/3
        line: message/4
        tell-status ajoin ["Paused at " file ":" line]
        either file = workbench/file [
            workbench/line: line
            show-source
        ] [show-file/at file line]
    ] [tell-status "Paused"]
    send-request/then [list-calls] func [answer] [
        if same? message workbench/paused [show-calls answer/1]
    ]
]

run-to-chosen-line: does [
    if all [debugger/is-stopped workbench/file workbench/line] [
        send-request reduce ['run-to-line workbench/file workbench/line]
    ]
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
