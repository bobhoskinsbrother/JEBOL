Rebol [title: "Code and debugging in the service-backed workbench"]

debugger-shortcuts: [f5 resume f10 step-over f11 step-into f9 step-out f8 run-to-line]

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
                        edit-breakpoint: toggle "Breakpoint..." do [set-face face false open-breakpoint-editor]
                        every-error: check "Stop at every error" do [choose-errors]
                    ]
                    group 2 [
                        group 2 [
                            files: code-file-list do [choose-file value]
                            source: code-source-list do [if value [click-line value]]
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
    keep-debugger-shortcuts
]

keep-debugger-shortcuts: func [/local capture?] [
    capture?: true? all [workbench/is-open workbench/page = 'code workbench/paused debugger/is-stopped]
    if capture? <> workbench/debugger-shortcuts? [
        capture-function-keys either capture? [extract debugger-shortcuts 2] [[]]
        workbench/debugger-shortcuts?: capture?
    ]
]

listen-for-debugger-shortcuts: closure [/local handler normal] [
    handler: workbench/window/data/handler
    normal: :handler/do-event
    handler/do-event: func [event] [
        unless use-debugger-shortcut event [normal event]
    ]
]

use-debugger-shortcut: func [event [event!] /local action] [
    unless all [
        event/type = 'control
        workbench/debugger-shortcuts?
        not workbench/dialog
        action: select debugger-shortcuts event/key
    ] [return false]
    either action = 'run-to-line [run-to-chosen-line] [go-on action]
    true
]

show-workbench-pause: closure [message [block!] /local file line reason] [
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
    reason: find message 'reason
    if all [reason reason/2 = 'error string? reason/3] [say-line reason/3]
    send-request/then [list-calls] func [answer] [
        if same? message workbench/paused [show-calls answer/1]
    ]
]

run-to-chosen-line: does [
    if all [debugger/is-stopped workbench/file workbench/line] [
        send-request reduce ['run-to-line workbench/file workbench/line]
    ]
]

open-breakpoint-editor: func [/local file line point options heading] [
    if workbench/dialog [exit]
    unless all [workbench/file workbench/line positive? workbench/line] [
        tell-status "Select a line first."
        exit
    ]
    file: workbench/file
    line: workbench/line
    point: breakpoint-at line
    options: either point [skip point 3] [[]]
    heading: ajoin ["Breakpoint at " file ":" line]
    workbench/dialog: view/no-wait/options [
        group 1 [
            breakpoint-heading: info "" options [size: 400x40]
            label "Stop only if"
            breakpoint-condition: field options [size: 400x40]
            label "Or print"
            breakpoint-message: field options [size: 400x40]
            breakpoint-status: info "" options [size: 400x40]
            group [
                save-breakpoint: button "Set breakpoint" do [save-breakpoint-editor]
                toggle "Cancel" do [close-dialog]
            ]
        ]
    ] [title: "Breakpoint"]
    workbench/breakpoint-editor: make map! reduce [
        'folder workbench/folder 'file file 'line line 'window workbench/dialog 'request none
    ]
    set-face in-dialog 'breakpoint-heading heading
    set-face in-dialog 'breakpoint-condition any [select options 'condition ""]
    set-face in-dialog 'breakpoint-message any [select options 'message ""]
    focus in-dialog 'breakpoint-condition
]

active-breakpoint-editor: func [/local editor] [
    all [
        editor: workbench/breakpoint-editor
        same? editor/window workbench/dialog
        strict-equal? editor/folder workbench/folder
        editor
    ]
]

save-breakpoint-editor: closure [/local editor request window] [
    unless editor: active-breakpoint-editor [exit]
    if all [editor/request select workbench/pending editor/request] [exit]
    request: line-breakpoint-request editor/file editor/line
        get-face in-dialog 'breakpoint-condition
        get-face in-dialog 'breakpoint-message
    window: workbench/dialog
    editor/request: workbench/request-number + 1
    set-face in-dialog 'breakpoint-status "Saving..."
    unless send-request/then request func [reply] [
        if same? window workbench/dialog [close-dialog]
    ] [
        unless workbench/answer [set-face in-dialog 'breakpoint-status "The dev tools' service is disconnected."]
    ]
]

show-breakpoint-refusal: func [number reason /local editor] [
    unless all [editor: active-breakpoint-editor number = editor/request] [return false]
    set-face in-dialog 'breakpoint-status reason
    true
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
