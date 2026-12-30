Rebol [title: "Read-only changes in the workbench"]

lay-out-changes: does [
    [
        group 1 [
            group [
                toggle "Files" do [set-face face false show-code-files]
                changes-since: info "" options [size: 260x40]
                hand-off-change: toggle "Open in my editor" do [
                    set-face face false hand-off-file workbench/change-file none
                ]
            ]
            group 2 [
                changed-paths: code-file-list do [if value [show-change pick workbench/changed value]]
                change-lines: info-area options [size: 550x190 max-size: 4000x3000]
            ]
        ]
    ]
]

show-code-files: does [
    workbench/change-file: none
    workbench/change-request: none
    mount-workbench-panel 'code-content workbench/parts/code-files
]

show-changed-files: func [files [block!] /since began [date!] /local current rows date-label clock] [
    workbench/changed: files
    if since [
        date-label: form began/date
        if clock: began/time [append date-label ajoin [" " clock/hour ":" next form 100 + clock/minute]]
        set-face face-of 'changes-since join "Since " date-label
    ]
    either empty? files [
        mount-workbench-panel 'ai-changes workbench/parts/no-ai-changes
        mount-workbench-panel 'code-changes workbench/parts/no-code-changes
        show-code-files
    ] [
        mount-workbench-panel 'ai-changes workbench/parts/ai-changes
        mount-workbench-panel 'code-changes workbench/parts/code-changes
        rows: collect [
            foreach row files [
                if row/1 = workbench/change-file [current: row]
                keep either row/3 [
                    ajoin [row/1 "  +" row/4 " -" row/6]
                ] [form row/1]
            ]
        ]
        show-list 'changed-paths rows
        if workbench/change-file [show-change any [current first files]]
    ]
]

show-changes: does [
    if empty? workbench/changed [exit]
    unless workbench/change-file [show-change first workbench/changed]
    mount-workbench-panel 'code-content workbench/parts/changes
    show-workbench-page 'code
]

show-change: closure [row [block! none!] /local path request] [
    unless row [exit]
    path: workbench/change-file: row/1
    choose-row 'changed-paths index? find/only workbench/changed row
    if not row/3 [
        workbench/change-request: none
        set-face face-of 'change-lines "This file has no text differences."
        exit
    ]
    request: workbench/change-request: workbench/request-number + 1
    set-face face-of 'change-lines "Loading the file's changes..."
    unless send-request/then reduce ['get-changes path] func [answer] [
        if request = workbench/change-request [
            set-face face-of 'change-lines either empty? answer/1 [
                "This file has no changes."
            ] [format-change answer/1/1/2]
        ]
    ] [
        unless workbench/answer [set-face face-of 'change-lines "The dev tools' service is disconnected."]
    ]
]

format-change: func [hunks [block!] /local old new lines] [
    if empty? hunks [return "This file has no text differences."]
    lines: collect [
        foreach hunk hunks [
            old: hunk/2
            new: hunk/4
            keep ajoin ["@@ -" old " +" new " @@" newline]
            foreach [kind text] hunk/6 [
                keep ajoin [
                    either kind = 'added ["    "] [pad-number old]
                    " "
                    either kind = 'removed ["    "] [pad-number new]
                    "  "
                    switch kind [added ["+ "] removed ["- "] unchanged ["  "]]
                    text newline
                ]
                unless kind = 'added [old: old + 1]
                unless kind = 'removed [new: new + 1]
            ]
        ]
    ]
    rejoin lines
]
