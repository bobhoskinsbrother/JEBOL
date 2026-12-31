Rebol [title: "The changes since the session began, read-only"]

show-changed-files: func [files [block!] /since began [date!] /local current rows clock added removed titles] [
    workbench/changed: files
    show-only 'activity-card either empty? files [[activity-title llm-work]] [[activity-title view-changes llm-work]]
    titles: either empty? files [["Files"]] [
        reduce ["Files" ajoin ["Changes (" length? files ")"]]
    ]
    unless equal? titles get-facet face-of 'code-view 'texts [
        name-tabs 'code-view titles
        lay-out-again
    ]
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
    show-list-in-place 'changed-paths rows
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
    path: row/1
    either path = workbench/change-file [
        choose-row/in-place 'changed-paths index? find/only workbench/changed row
    ] [choose-row 'changed-paths index? find/only workbench/changed row]
    workbench/change-file: path
    name-shown-file
    unless row/3 [
        workbench/change-request: none
        show-change-text "This file has no text differences."
        exit
    ]
    request: workbench/change-request: workbench/request-number + 1
    unless path = workbench/change-shown [show-change-text "Loading the file's changes..."]
    unless send-request/then reduce ['get-changes path] func [answer] [
        if request = workbench/change-request [
            either empty? answer/1 [show-change-text "This file has no changes."] [
                show-change-lines path colour-change answer/1/1/2
            ]
        ]
    ] [
        unless workbench/answer [show-change-text "The dev tools' service is disconnected."]
    ]
]

show-change-text: func [text [string!]] [
    workbench/change-shown: none
    show-list 'change-lines reduce [text]
]

show-change-lines: func [path [file!] rows [block!]] [
    either path = workbench/change-shown [show-list-in-place 'change-lines rows] [show-list 'change-lines rows]
    workbench/change-shown: path
]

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
