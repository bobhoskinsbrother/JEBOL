Rebol [title: "The dev tools' window"]

import 'json

do %messages.reb
do %tools.reb
do %owner-link.reb
do %service-folders.reb
do %newer-versions.reb
do %workbench-layout.reb
do %workbench-start.reb
do %workbench-ai.reb
do %workbench-code.reb
do %workbench-debug.reb
do %workbench-changes.reb
do %workbench-package.reb

most-lines: 2000

workbench: make object! [
    window: none
    names: none
    is-open: false
    browser?: false
    dialog: none
    size-laid-out: none
    small?: false
    tools: none
    recent: copy []
    reopen-recent?: false
    folder: none
    title: none
    entry: none
    page: 'start
    pending: make map! []
    request-number: 0
    answer: none
    opening?: false
    creating?: false
    created?: false
    place: 'window
    running?: false
    attached?: false
    paused: none
    packaging?: false
    printed: copy [""]
    output-rows: copy []
    files: copy []
    files-changed?: false
    looked-at: now/precise
    file: none
    line: none
    source: copy []
    source-rows: copy []
    source-request: none
    breakpoints: copy []
    breakpoint-editor: none
    debugger-shortcuts?: false
    calls: copy []
    call: none
    values: copy []
    value: none
    files-folded?: false
    paused-folded?: false
    ai-enabled?: false
    ai-abilities: copy []
    ai-work: copy []
    ai-rows: copy []
    changed: copy []
    changed-since: none
    change-file: none
    change-shown: none
    change-request: none
    package-check-request: none
    package-files: copy []
]

face-of: func [name [word!] /local found] [
    if all [workbench/browser? found: browser-connection-face name] [return found]
    select workbench/names name
]

in-dialog: func [name [word!]] [get-panel-var workbench/dialog name]

press: func [name [word!]] [do-face face-of name]

is-chosen: func [name [word!]] [true? get-face face-of name]

is-shown: func [window [gob! none!]] [
    true? all [window find system/view/screen-gob window]
]

close-dialog: does [
    if workbench/dialog [unview workbench/dialog]
    workbench/dialog: none
]

tell-state: func ["Says what the app is doing, beside a dot of the tone's colour." text [string!] tone [word!]] [
    set-face/field face-of 'status tone 'tone
    set-face face-of 'status text
]

tell-notice: func ["Says what came of the last thing that was asked." text [string!]] [
    set-face face-of 'notice text
    show-only 'page-row compose [pages (either empty? text [[]] ['notice]) browser-service change-service]
]

tell-user: func [text [string!]] [
    tell-notice any [find-first-line text ""]
    say-line text
]

find-first-line: func [text [string!]] [
    foreach line split text newline [
        unless empty? trim copy line [return line]
    ]
    none
]

escape-code: [#"^(esc)" #"[" any [digits | #";"] skip]

strip-escapes: func ["Takes the colours a terminal would show out of a text." text [string!] /local from upto] [
    parse text [
        any [from: escape-code upto: (remove/part from upto) :from | skip]
    ]
    text
]

wrap-line: func ["Splits a line into parts a list this wide can show." line [string!] width [integer!]] [
    if width < 20 [width: 20]
    if width >= length? line [return reduce [line]]
    collect [
        while [width < length? line] [
            keep copy/part line width
            line: skip line width
        ]
        keep copy line
    ]
]

text-width: func ["Returns how wide a face draws a text." face [object!] text [string!] /local style] [
    style: face-font? face
    first size-text make gob! compose/deep/only [
        size: 10000x100
        text: (reduce ['font style/font 'para style/para 'anti-alias style/anti-alias text])
    ]
]

wrap-words: func [
    "Splits a line between words into parts that fit a face's width."
    face [object!] line [string!] width [integer!] /local part longer
] [
    if width >= text-width face line [return reduce [line]]
    part: copy ""
    collect [
        foreach word split line " " [
            longer: either empty? part [copy word] [ajoin [part " " word]]
            if all [not empty? part width < text-width face longer] [
                keep part
                longer: copy word
            ]
            part: longer
        ]
        keep part
    ]
]

say: func ["Prints a text at the end of the output." text [string!] /local lines at] [
    if empty? text [exit]
    text: strip-escapes copy text
    lines: split text #"^/"
    at: length? workbench/printed
    append last workbench/printed detab first lines
    foreach line next lines [append workbench/printed detab copy line]
    show-output-from at
]

show-output: does [show-output-from 1]

show-output-from: func [at [integer!] /local gone] [
    wrap-from workbench/output-rows workbench/printed at :wrap-line columns-of 'output
    gone: drop-oldest workbench/printed workbench/output-rows most-lines
    show-list-in-place/follow/dropped 'output join-rows workbench/output-rows gone
]

say-line: func [text [string!]] [
    unless empty? last workbench/printed [append workbench/printed copy ""]
    say join text newline
]

receive-message: func [message] [
    if integer? first message [
        if select workbench/pending message/1 [show-command-answer message]
        exit
    ]
    switch message/1 [
        recent-apps [
            workbench/recent: message/2
            show-recent-apps
            if workbench/reopen-recent? [
                workbench/reopen-recent?: false
                unless empty? workbench/recent [open-recent 1]
            ]
        ]
        current-app [unless message/2 = 'none [show-current-app message]]
        script-files [
            workbench/files: message/2
            show-list 'files collect [foreach file workbench/files [keep to string! file]]
        ]
        changed-files [
            either message/2 = 'since [
                show-changed-files/since message/4 message/3
            ] [show-changed-files copy []]
        ]
        file-saved [
            workbench/files-changed?: true
            if all [workbench/page = 'package message/2 = %app.reb] [check-package-page]
        ]
        breakpoints [workbench/breakpoints: message/2 show-source]
        llm-permissions [
            either block? message/2 [
                show-ai-permissions true message/2
            ] [show-ai-permissions false copy ability-words]
        ]
        llm-connected [add-ai-work join message/3 " connected"]
        llm-disconnected [add-ai-work join message/3 " disconnected"]
        action-performed [add-ai-work ajoin [message/3 ": " message/5]]
        app-output-printed packaging-output-printed [say message/2]
        app-state [show-app-state message]
        packaging-started [
            workbench/packaging?: true
            clear-package-files
            tell-notice "Packaging..."
            show-run-controls
        ]
        package-created [record-package-file message/2 message/3]
        packaging-finished [
            workbench/packaging?: false
            show-run-controls
        ]
        service-stopped [
            tell-state message/3 'bad
            either workbench/browser? [
                set-face face-of 'browser-service message/3
            ] [workbench/is-open: false]
        ]
    ]
]

show-current-app: func [message] [
    workbench/entry: message/6
    workbench/title: message/4
    set-face face-of 'app-name message/4
    if strict-equal? workbench/folder message/2 [exit]
    if workbench/folder [
        workbench/printed: copy/deep [""]
        show-output
    ]
    workbench/folder: message/2
    workbench/running?: workbench/attached?: workbench/packaging?: false
    workbench/paused: none
    forget-stop
    set-face face-of 'every-error false
    clear workbench/ai-work
    show-ai-work
    reset-package-page message/8
    show-file none
    show-changed-files copy []
    show-ai-permissions false copy ability-words
    tell-state "Not running" 'idle
    show-workbench-tabs
]

send-request: func [request /then action [any-function!] /local number] [
    number: workbench/request-number: workbench/request-number + 1
    put workbench/pending number reduce [request/1 workbench/folder :action]
    workbench/answer: none
    unless owner-link/send head insert copy request number [
        remove/key workbench/pending number
        tell-user "The dev tools' service is disconnected."
        return false
    ]
    not all [workbench/answer workbench/answer/2 = 'failed]
]

show-command-answer: func [answer /local pending name action] [
    pending: select workbench/pending answer/1
    name: pending/1
    remove/key workbench/pending answer/1
    if name = 'open-app [workbench/opening?: false]
    if name = 'create-app [workbench/creating?: false]
    if all [not find [open-app create-app] name not strict-equal? pending/2 workbench/folder] [exit]
    workbench/answer: answer
    if name = 'check-package [
        if answer/1 = workbench/package-check-request [show-package-check answer/4]
        exit
    ]
    if answer/2 = 'failed [
        show-refusal name answer/1 answer/4
        exit
    ]
    if :pending/3 [
        action: :pending/3
        action skip answer 2
        exit
    ]
    switch name [
        create-app [
            workbench/created?: true
            open-app answer/3
        ]
        package-app package-release [tell-notice "The packages are ready."]
    ]
]

show-refusal: func [name [word!] number [integer!] why [string!]] [
    switch/default name [
        set-breakpoint [unless show-breakpoint-refusal number why [tell-user why]]
        get-changes [if number = workbench/change-request [show-change-text why]]
        open-app create-app [
            if name = 'open-app [workbench/created?: false]
            tell-notice why
        ]
        allow-llm block-llm [
            show-ai-permissions workbench/ai-enabled? workbench/ai-abilities
            tell-notice why
        ]
        run-app restart-app [unless find ["Stopped" "Restarted"] why [tell-notice any [find-first-line why ""]]]
    ] [unless find ["Stopped" "Restarted"] why [tell-user why]]
]

open-app: func [folder [file!]] [
    if workbench/opening? [return false]
    workbench/opening?: true
    tell-notice "Opening the app..."
    unless send-request/then reduce ['open-app folder] :finish-opening [
        workbench/opening?: false
        return false
    ]
    true
]

finish-opening: func [answer] [
    close-dialog
    tell-notice ""
    either workbench/created? [
        workbench/created?: false
        offer-created-app
    ] [show-workbench-page 'code]
    either workbench/paused [show-pause workbench/paused] [show-file find-entry]
]

copy-workbench-text: func [text [string!]] [
    tell-notice either error? try [write clipboard:// text] ["The clipboard is unavailable."] ["Copied."]
]

open-owner-workbench: func [given-tools [file! none!] folder [file! none!] /reopen /local opened] [
    opened: owner-link/connect
    if string? opened [print opened quit/return 1]
    workbench/reopen-recent?: true? all [reopen none? folder]
    open-window given-tools folder
    run-window
]

open-window: func [given-tools [file! none!] folder [file! none!] /browser] [
    workbench/browser?: true? browser
    either browser [do %browser-controls.reb] [workbench/tools: find-tools given-tools]
    show-workbench
    if browser [
        browser-connections/load-history
        browser-connections/use-page-origin select system/options 'page-origin
        clear-browser-app
        open-browser-connection
        unless empty? browser-connections/host-address [
            connect-to-service/at browser-connections/host-address
        ]
        exit
    ]
    watch-for-newer-versions
    owner-link/deliver :receive-message
    if folder [open-app folder]
]

take-turn: func ["Handles what has happened in the window and in the service."] [
    either owner-link/socket [
        wait [gui-event-port owner-link/socket 0.1]
    ] [wait [gui-event-port 0.1]]
    owner-link/deliver :receive-message
    if all [owner-link/socket owner-link/lost?] [show-lost-service]
    newer-versions/read-on
    unless is-shown workbench/dialog [workbench/dialog: none]
    either is-shown workbench/window [
        fit-window
        if 0:00:00.5 < difference now/precise workbench/looked-at [
            workbench/looked-at: now/precise
            if workbench/files-changed? [show-saved-files]
        ]
        show-now
    ] [
        workbench/is-open: false
        if workbench/browser? [close-browser-connection]
        keep-debugger-shortcuts
        owner-link/disconnect
    ]
]

show-lost-service: does [
    owner-link/disconnect
    either workbench/browser? [
        clear-browser-app
        set-face face-of 'browser-service "Disconnected. Connect again to continue."
    ] [
        workbench/running?: workbench/attached?: false
        workbench/paused: none
        forget-stop
        tell-state "The dev tools' service is disconnected." 'bad
    ]
]

run-window: does [
    while [workbench/is-open] [take-turn]
]
