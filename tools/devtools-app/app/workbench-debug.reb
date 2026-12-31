Rebol [title: "The workbench's paused app: its calls, variables and breakpoints"]

debugger-shortcuts: [f5 resume f10 step-over f11 step-into f9 step-out f8 run-to-line]

show-run-tools: does [
    show-only 'run-tools case [
        workbench/paused [[go over into out run-to again edit-breakpoint fold-paused]]
        workbench/running? [[pause again edit-breakpoint every-error]]
        true [[edit-breakpoint every-error]]
    ]
    show-code-rails
    keep-debugger-shortcuts
]

keep-debugger-shortcuts: func [/local capture?] [
    capture?: true? all [workbench/is-open workbench/page = 'code workbench/paused]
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

go-on: func [action [word!]] [if workbench/paused [send-request reduce [action]]]

ask-to-pause: does [if workbench/attached? [send-request [pause]]]

run-to-chosen-line: does [
    if all [workbench/paused workbench/file workbench/line] [
        send-request reduce ['run-to-line workbench/file workbench/line]
    ]
]

show-pause: closure [message [block!] /local reason] [
    show-code-files
    show-workbench-page 'code
    reason: find message 'reason
    either file? message/3 [
        tell-state ajoin ["Paused at " message/3 ":" message/4] 'busy
        either all [message/3 = workbench/file not empty? workbench/source] [
            workbench/line: message/4
            show-source
        ] [show-file/at message/3 message/4]
    ] [tell-state "Paused" 'busy]
    if all [reason reason/2 = 'error string? reason/3] [
        tell-notice reason/3
        say-line reason/3
    ]
    send-request/then [list-calls] func [answer] [
        if same? message workbench/paused [show-calls answer/1]
    ]
]

forget-stop: does [
    workbench/line: workbench/call: workbench/value: none
    clear workbench/calls
    clear workbench/values
    show-list 'calls copy []
    show-list 'values copy []
    show-run-controls
    show-source
]

show-calls: func [frames [block!]] [
    workbench/calls: frames
    show-list 'calls collect [
        foreach frame frames [
            keep/only reduce ['plain frame/2 'faint ajoin ["  " frame/3 ":" frame/4]]
        ]
    ]
    unless empty? frames [choose-call 1]
]

choose-call: func [number [integer!] /local frame] [
    unless frame: pick workbench/calls number [exit]
    workbench/call: frame/1
    choose-row 'calls number
    unless empty? frame/3 [
        either frame/3 <> workbench/file [show-file/at frame/3 frame/4] [
            workbench/line: frame/4
            show-source
        ]
    ]
    show-values frame/1
]

find-call: func [id [integer!] /local at] [
    at: workbench/calls
    while [not tail? at] [
        if at/1/1 = id [return at]
        at: next at
    ]
    head at
]

show-values: closure [frame [integer!] /local pause] [
    clear workbench/values
    workbench/value: none
    pause: workbench/paused
    send-request/then reduce ['list-variables frame 'with-references] func [answer /local row] [
        unless all [frame = workbench/call same? pause workbench/paused] [exit]
        foreach scope answer/1 [
            row: make-value-row 0 none scope/1 none scope/3
            row/contents: scope/2
            append/only workbench/values row
        ]
        draw-values
        unless empty? workbench/values [open-value 1]
    ]
]

make-value-row: func [depth [integer!] holder [integer! none!] name [string!] value [string! none!] parts [integer!]] [
    make map! reduce ['depth depth 'holder holder 'name name 'value value 'parts parts 'is-open false]
]

draw-values: does [
    show-list 'values collect [
        foreach row workbench/values [
            keep/only append reduce [
                'faint append append/dup copy "" "  " row/depth case [
                    row/parts = 0 ["  "]
                    row/is-open ["- "]
                    true ["+ "]
                ]
                'definition row/name
            ] either row/value [
                append copy ['plain ": "] first colour-source reduce [replace/all copy row/value #"^/" #" "]
            ] [[]]
        ]
    ]
    if workbench/value [choose-row 'values workbench/value]
]

show-parts: func [row parts /local at] [
    unless at: find/only workbench/values row [exit]
    row/is-open: true
    at: next at
    foreach part parts [
        at: insert/only at make-value-row row/depth + 1 row/parts part/1 part/2 any [part/3 0]
    ]
    draw-values
]

open-value: closure [number [integer!] /local row] [
    row: workbench/values/:number
    either row/is-open [
        close-value number
        draw-values
    ] [
        either row/contents [show-parts row row/contents] [
            send-request/then reduce ['inspect-value row/parts] func [answer] [show-parts row answer/4]
        ]
    ]
]

close-value: func [number [integer!] /local row at] [
    row: workbench/values/:number
    row/is-open: false
    at: skip workbench/values number
    while [all [not tail? at at/1/depth > row/depth]] [remove at]
]

choose-value: func [number [integer! none!] /local row] [
    unless row: all [number pick workbench/values number] [exit]
    workbench/value: number
    set-face face-of 'new-value any [row/value ""]
    if row/parts > 0 [open-value number]
]

change-value: func [/local row] [
    unless row: all [workbench/value pick workbench/values workbench/value] [exit]
    unless row/holder [exit]
    send-request/then reduce ['set-variable row/holder row/name get-face face-of 'new-value] func [answer] [
        if workbench/call [choose-call index? find-call workbench/call]
    ]
]

open-breakpoint-editor: func [/local file line point options heading] [
    if workbench/dialog [exit]
    unless all [workbench/file workbench/line positive? workbench/line] [
        tell-notice "Select a line first."
        exit
    ]
    file: workbench/file
    line: workbench/line
    point: breakpoint-at line
    options: either point [skip point 3] [[]]
    heading: ajoin ["Breakpoint at " file ":" line]
    workbench/dialog: view-dialog "Breakpoint" [
        breakpoint-heading: title ""
        text "Stop only if"
        breakpoint-condition: short-field options [size: 400x40]
        text "Or print"
        breakpoint-message: short-field options [size: 400x40]
        breakpoint-status: text "" options [size: 400x20]
        group [
            save-breakpoint: button "Set breakpoint" do [save-breakpoint-editor]
            outline-button "Cancel" do [close-dialog]
        ]
    ]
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

line-breakpoint-request: func [file line condition message /local request] [
    request: reduce ['set-breakpoint file line]
    unless empty? condition [append request reduce ['condition condition]]
    unless empty? message [append request reduce ['message message]]
    request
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
