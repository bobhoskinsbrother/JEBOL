Rebol [title: "The changes since the session began, read-only"]

show-changed-files: func [files [block!] /since began [date!] /local current rows clock added removed] [
    workbench/changed: files
    show-only 'activity-card either empty? files [[activity-title llm-work]] [[activity-title view-changes llm-work]]
    name-tabs 'code-view either empty? files [["Files"]] [
        reduce ["Files" ajoin ["Changes (" length? files ")"]]
    ]
    lay-out-again
    if empty? files [
        if workbench/change-file [show-code-files]
        exit
    ]
    if since [
        clock: began/time
        workbench/changed-since: ajoin ["Since " began/date either clock [
            ajoin [" " clock/hour ":" next form 100 + clock/minute]
        ] [""]]
    ]
    rows: collect [
        foreach row files [
            if row/1 = workbench/change-file [current: row]
            keep either row/3 [ajoin [row/1 "  +" row/4 " -" row/6]] [form row/1]
        ]
    ]
    show-list 'changed-paths rows
    if workbench/change-file [show-change any [current first files]]
]

show-changes: does [
    if empty? workbench/changed [exit]
    unless workbench/change-file [show-change first workbench/changed]
    show-code-view 2
    show-workbench-page 'code
]

show-change: closure [row [block! none!] /local path request] [
    unless row [exit]
    path: workbench/change-file: row/1
    choose-row 'changed-paths index? find/only workbench/changed row
    name-shown-file
    unless row/3 [
        workbench/change-request: none
        show-change-text "This file has no text differences."
        exit
    ]
    request: workbench/change-request: workbench/request-number + 1
    show-change-text "Loading the file's changes..."
    unless send-request/then reduce ['get-changes path] func [answer] [
        if request = workbench/change-request [
            either empty? answer/1 [show-change-text "This file has no changes."] [
                show-list 'change-lines colour-change answer/1/1/2
            ]
        ]
    ] [
        unless workbench/answer [show-change-text "The dev tools' service is disconnected."]
    ]
]

show-change-text: func [text [string!]] [show-list 'change-lines reduce [text]]

colour-change: func [
    "The changed lines as rows for a code-list: those added as strings are coloured, those removed as marks are."
    hunks [block!]
    /local old new
] [
    if empty? hunks [return ["This file has no text differences."]]
    collect [
        keep/only reduce ['faint any [workbench/changed-since ""]]
        foreach hunk hunks [
            old: hunk/2
            new: hunk/4
            keep/only reduce ['faint ajoin ["Line " new]]
            foreach [kind text] hunk/6 [
                keep/only reduce [
                    'faint ajoin [
                        either kind = 'added ["    "] [pad-number old] " "
                        either kind = 'removed ["    "] [pad-number new] "  "
                    ]
                    select [added string removed mark unchanged plain] kind
                    join select [added "+ " removed "- " unchanged "  "] kind text
                ]
                unless kind = 'added [old: old + 1]
                unless kind = 'removed [new: new + 1]
            ]
        ]
    ]
]
