Rebol [title: "The dev tools' window"]

either all [value? 'browser-workbench? browser-workbench?] [
    do %messages.reb
    do %tools.reb
    do %debug.reb
] [do %service.reb]
do %together.reb
do %tests.reb

platform-names: ["Linux" "Mac" "Windows" "Web" "Android" "iOS"]
place-names: ["Window" "Page" "Browser" "Android" "iOS simulator"]
places: [window page browser android ios]

most-lines: 2000

workbench: make object! [
    window: none
    dialog: none
    java: none
    tools: none
    folder: none
    file: none
    source-request: none
    breakpoint-editor: none
    debugger-shortcuts?: false
    reopen-recent?: false
    package-check-request: none
    package-files: copy []
    pending: make map! []
    running?: false
    packaging?: false
    line: none
    files: copy []
    breakpoints: copy []
    opening?: false
    creating?: false
    created?: false
    paused: none
    client: none
    remote?: false
    browser?: false
    awaiting: make map! []
    request-number: 0
    answer: none
    recent: copy []
    entry: none
    files-changed?: false
    looked-at: now/precise
    source: copy []
    source-tones: copy []
    printed: copy [""]
    calls: copy []
    call: none
    values: copy []
    value: none
    is-open: false
    parts: make map! []
    pages: make map! []
    page: 'start
    place: 'window
    place-choice: 'window
    run-port: copy ""
    run-device: copy ""
    ai-enabled?: false
    ai-abilities: copy []
    changed: copy []
    change-file: none
    change-request: none
    room: none
    size-left: none
]

ask-for-folder: func [title [string!]] [request-dir/title title]
tell-user: func [text [string!]] [say text]

face-of: func [name [word!] /local names found] [
    if all [workbench/browser? found: browser-connection-face name] [return found]
    foreach part append values-of workbench/parts values-of workbench/pages [
        if all [names: select part 'names found: select names name] [return found]
    ]
    get-panel-var workbench/window name
]

press: func [name [word!]] [do-face face-of name]

show-list: func [name [word!] rows [block!]] [
    set-face/list face-of name reduce ['list rows 'value none]
]

choose-row: func [name [word!] row [integer! none!] /local box] [
    set-face face-of name row
    box: first select face-of name 'faces
    if row [
        append box/state/selected row
        do-style box 'on-update none
        bring-into-view face-of name row
    ]
]

bring-into-view: func [list [object!] row [integer!] /local rows lines hidden top bar box] [
    box: list/faces/1
    bar: list/faces/2
    rows: length? box/facets/contents
    lines: to integer! box/gob/size/y / box/facets/row-size/y
    hidden: rows - lines
    if hidden > 0 [
        top: max 0 min hidden row - to integer! lines / 2
        set-face bar to percent! top / hidden
        do-style box 'on-scroll bar
    ]
]

tell-status: func [text [string!]] [
    set-face face-of 'status text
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

columns-of: func [name [word!] /local box size] [
    box: first select face-of name 'faces
    size: face-char-size? box
    to integer! box/gob/size/x / max 1 size/x
]

say: func ["Prints a text at the end of the output." text [string!] /local lines] [
    text: strip-escapes copy text
    lines: split text #"^/"
    append last workbench/printed detab first lines
    foreach line next lines [append workbench/printed detab copy line]
    if most-lines < length? workbench/printed [
        remove/part workbench/printed (length? workbench/printed) - most-lines
    ]
    show-output
]

show-output: func [/local width rows] [
    width: columns-of 'output
    rows: collect [foreach line workbench/printed [keep wrap-line line width]]
    show-list 'output rows
    bring-into-view face-of 'output length? rows
]

say-line: func [text [string!]] [
    unless empty? last workbench/printed [append workbench/printed copy ""]
    say join text newline
]

receive-message: func [message /local rows] [
    if integer? first message [
        if select workbench/pending message/1 [show-command-answer message exit]
        if select workbench/awaiting message/1 [put workbench/awaiting message/1 message exit]
        if message/1 = workbench/request-number [workbench/answer: message]
        exit
    ]
    switch message/1 [
        recent-apps [
            workbench/recent: message/2
            either workbench/remote? [update-start-apps] [
                rows: collect [foreach app message/2 [keep app/2]]
                show-list 'recent rows
            ]
            if workbench/reopen-recent? [
                workbench/reopen-recent?: false
                unless empty? workbench/recent [open-recent 1]
            ]
        ]
        current-app [
            if message/2 = 'none [exit]
            workbench/entry: message/6
            if workbench/remote? [set-face face-of 'folder message/4]
            if strict-equal? workbench/folder message/2 [show-ai-settings exit]
            workbench/paused: none
            forget-stop
            sharing/is-stop-shown: sharing/is-pause-wanted: false
            sharing/held-since: none
            either workbench/remote? [
                debugger/connection: none
                debugger/is-stopped: false
            ] [
                let-go-of-open-app
                debugger/in-view?: false
                debugger: workbench/client/current-app/debug
                debugger/in-view?: true
            ]
            set-face face-of 'every-error debugger/error-filter = 'every
            workbench/running?: false
            workbench/packaging?: false
            testing/running?: false
            testing/is-wanted-again: false
            clear testing/outcomes
            unless workbench/remote? [show-list 'test-list []]
            if workbench/folder [
                workbench/printed: copy/deep [""]
                show-output
            ]
            sharing/given-up: none
            sharing/settings-seen: none
            clear sharing/work
            sharing/is-work-seen: false
            show-list 'llm-work either workbench/remote? [["AI activity will appear here."]] [[]]
            workbench/folder: message/2
            workbench/line: none
            either workbench/remote? [
                reset-package-page message/8
                show-file none
                show-changed-files copy []
                show-ai-permissions false copy ability-words
                show-workbench-tabs
            ] [
                show-ai-settings
                set-face face-of 'folder shorten-path to-local-file workbench/folder
            ]
        ]
        script-files [
            workbench/files: message/2
            show-list 'files collect [foreach file workbench/files [keep to string! file]]
        ]
        changed-files [
            if workbench/remote? [
                either message/2 = 'since [
                    show-changed-files/since message/4 message/3
                ] [show-changed-files copy []]
            ]
        ]
        file-saved [
            workbench/files-changed?: true
            if all [workbench/remote? workbench/page = 'package message/2 = %app.reb] [check-package-page]
        ]
        breakpoints [workbench/breakpoints: message/2 show-source]
        llm-permissions [
            either workbench/remote? [
                either block? message/2 [
                    show-ai-permissions true message/2
                ] [show-ai-permissions false copy ability-words]
            ] [show-ai-settings]
        ]
        llm-connected [add-work join message/3 " connected"]
        llm-disconnected [add-work join message/3 " disconnected"]
        action-performed [add-work message/5]
        app-output-printed [say message/2]
        app-state [show-app-state message]
        packaging-started [
            workbench/packaging?: true
            if workbench/remote? [clear-package-files]
            tell-status "Packaging"
        ]
        packaging-output-printed [say message/2]
        package-created [if workbench/remote? [record-package-file message/2 message/3]]
        packaging-finished [workbench/packaging?: false]
        tests-started test-passed test-failed tests-finished [unless workbench/remote? [show-test-event message]]
        service-stopped [
            tell-status message/3
            either workbench/browser? [
                set-face face-of 'browser-service message/3
            ] [workbench/is-open: false]
        ]
    ]
]

transmit-request: func [request] [
    either workbench/remote? [owner-link/send request] [
        service/take-message workbench/client messages/write-message request
        true
    ]
]

ask-service: func [request /local number answer deadline] [
    number: workbench/request-number: workbench/request-number + 1
    workbench/answer: none
    if workbench/remote? [put workbench/awaiting number 'waiting]
    transmit-request head insert copy request number
    either workbench/remote? [
        deadline: now/precise + owner-link/usual-wait
        while [all [not owner-link/lost? now/precise < deadline]] [
            owner-link/deliver :receive-message
            if block? answer: select workbench/awaiting number [break]
            wait [owner-link/socket 0.05]
        ]
        remove/key workbench/awaiting number
        unless block? answer [
            tell-user "The dev tools' service did not answer."
            return none
        ]
    ] [answer: workbench/answer]
    unless answer [return none]
    if answer/2 = 'failed [tell-user answer/4 return none]
    skip answer 2
]

open-app: func [folder [file!] /local result] [
    if workbench/remote? [
        if workbench/opening? [return false]
        workbench/opening?: true
        tell-status "Opening the app..."
        unless send-request/then reduce ['open-app folder] :finish-opening [
            workbench/opening?: false
            return false
        ]
        return true
    ]
    workbench/opening?: true
    result: ask-service reduce ['open-app dirize clean-path folder]
    workbench/opening?: false
    unless result [return false]
    finish-opening result
    true
]

finish-opening: func [answer] [
    if workbench/remote? [
        close-dialog
        either workbench/created? [
            workbench/created?: false
            offer-created-app
        ] [show-workbench-page 'code]
        if workbench/paused [show-pause workbench/paused exit]
    ]
    show-file find-entry
    tell-status "Ready"
    if workbench/paused [show-pause workbench/paused]
]

longest-path-shown: 30

shorten-path: func ["Returns the end of a path that is too long to show." path [string!]] [
    either longest-path-shown < length? path [
        join "..." skip tail path 3 - longest-path-shown
    ] [path]
]

find-entry: does [
    either find workbench/files workbench/entry [workbench/entry] [first workbench/files]
]

show-file: closure [file [file! none!] /at line [integer!] /local answer sent] [
    unless file [
        workbench/file: none
        workbench/line: none
        workbench/source-request: none
        clear workbench/source
        clear workbench/source-tones
        show-list 'source []
        exit
    ]
    if workbench/remote? [
        if file <> workbench/file [
            workbench/file: file
            workbench/line: none
            clear workbench/source
            clear workbench/source-tones
            show-list 'source []
        ]
        if at [workbench/line: line]
        sent: workbench/source-request: workbench/request-number + 1
        send-request/then reduce ['read-file file] func [answer] [
            if sent = workbench/source-request [show-file-text file answer/2]
        ]
        exit
    ]
    unless answer: ask-service reduce ['read-file file] [exit]
    show-file-text file answer/2
]

show-file-text: func [file text] [
    if file <> workbench/file [workbench/line: none]
    workbench/file: file
    workbench/source: split replace/all text "^-" "    " #"^/"
    if workbench/remote? [workbench/source-tones: read-source-tones workbench/source]
    choose-row 'files index? find workbench/files file
    show-source
]

watch-files: does [
    unless workbench/remote? [service/watch-files]
    unless workbench/files-changed? [exit]
    workbench/files-changed?: false
    if all [not workbench/remote? is-chosen 'test-on-save] [start-tests]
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
        not point [digit-wide-space]
        workbench/remote? [
            case [
                point/3 = 'pending [#"○"]
                point/4 [#"◉"]
                true [#"●"]
            ]
        ]
        point/4 [#"+"]
        all [debugger/connection point/3 = 'pending] [#"?"]
        true [#"*"]
    ]
]

show-source: func [/local rows line prefix palette] [
    unless workbench/file [exit]
    palette: if workbench/remote? [source-palette]
    rows: collect [
        repeat line length? workbench/source [
            prefix: ajoin [mark-line line " " pad-number line "  "]
            keep/only either palette [
                coloured-source-row prefix workbench/source-tones/:line palette
            ] [join prefix workbench/source/:line]
        ]
    ]
    show-list 'source rows
    if all [workbench/line positive? workbench/line workbench/line <= length? workbench/source] [
        choose-row 'source workbench/line
    ]
]

is-chosen: func [name [word!]] [true? get-face face-of name]

list-chosen-platforms: func [names [block!] /local at] [
    collect [
        repeat at length? names [
            if is-chosen names/:at [keep platform-switches/:at]
        ]
    ]
]

choose-java: func [/local home] [
    workbench/java: find-java
    if workbench/java [return workbench/java]
    say-line ajoin ["The dev tools need a JDK of " oldest-java " or later, and none was found. Choose its folder."]
    if all [
        home: ask-for-folder "Where is the JDK?"
        ask-service reduce ['set-java dirize clean-path home]
    ] [workbench/java: find-java]
    workbench/java
]

has-tools: does [
    unless workbench/java [choose-java]
    unless workbench/java [return false]
    unless workbench/tools [
        tell-user "jebol-devtools.jar is not beside this app."
        return false
    ]
    true
]

send-command: func [request] [
    unless workbench/remote? [
        unless has-tools [return false]
        commands/java: workbench/java
        commands/tools: workbench/tools
    ]
    send-request request
]

send-request: func [request /then action [any-function!] /local number] [
    number: workbench/request-number: workbench/request-number + 1
    put workbench/pending number reduce [request/1 workbench/folder :action]
    workbench/answer: none
    unless transmit-request head insert copy request number [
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
    if all [name = 'check-package workbench/remote?] [
        if answer/1 = workbench/package-check-request [show-package-check answer/4]
        exit
    ]
    if answer/2 = 'failed [
        if all [workbench/remote? name = 'set-breakpoint show-breakpoint-refusal answer/1 answer/4] [exit]
        if all [workbench/remote? name = 'get-changes] [
            if answer/1 = workbench/change-request [set-face face-of 'change-lines answer/4]
            exit
        ]
        if all [workbench/remote? find [open-app create-app allow-llm block-llm] name] [
            if name = 'open-app [workbench/created?: false]
            if find [allow-llm block-llm] name [show-ai-permissions workbench/ai-enabled? workbench/ai-abilities]
            tell-status answer/4
            exit
        ]
        either name = 'run-tests [finish-tests answer/4] [
            unless find ["Stopped" "Restarted"] answer/4 [tell-user answer/4]
        ]
        exit
    ]
    if :pending/3 [
        action: :pending/3
        action skip answer 2
        exit
    ]
    switch name [
        list-calls [show-calls answer/3]
        create-app [
            workbench/created?: workbench/remote?
            open-app answer/3
        ]
        run-tests [finish-tests none]
        package-app package-release [unless workbench/running? [tell-status "Done"]]
    ]
]

platform-words: func [switches] [
    collect [
        foreach flag switches [
            either flag = "--desktop" [keep [linux mac windows]] [keep to word! skip flag 2]
        ]
    ]
]

start-new: func [folder [file!] title [string! none!] id [string! none!] platforms [block!] /local request] [
    request: reduce ['create-app folder 'platforms platform-words platforms]
    if title [append request reduce ['title title]]
    if id [append request reduce ['id id]]
    if send-command request [tell-status "Making the app" return true]
    false
]

chosen-place: func [/local at] [
    if workbench/remote? [return workbench/place]
    repeat at length? places [
        if is-chosen pick [in-window on-page in-browser on-android on-ios] at [return places/:at]
    ]
    'window
]

start-run: func [/local request device port place] [
    unless has-app [exit]
    if sharing/joined [
        tell-user "The app is open already. Stop it first to run it another way."
        exit
    ]
    place: chosen-place
    request: reduce ['run-app 'place place]
    device: either workbench/remote? [either find [android ios] place [workbench/run-device] [""]]
        [trim copy get-face face-of 'device]
    unless empty? device [append request reduce ['device device]]
    port: either workbench/remote? [either find [page browser] place [workbench/run-port] [""]]
        [trim copy get-face face-of 'port]
    unless empty? port [
        unless parse port [some digits] [tell-user "Enter a port number." exit]
        append request reduce ['port to integer! port]
    ]
    send-command request
]

start-package: func [/local request platforms] [
    unless has-app [exit]
    platforms: list-chosen-platforms [for-linux for-mac for-windows for-web for-android for-ios]
    request: reduce [either is-chosen 'as-release ['package-release] ['package-app] 'platforms platform-words platforms]
    if is-chosen 'as-service [append request 'as-service]
    send-command request
]

has-app: does [
    any [
        workbench/folder
        (tell-user "Open an app first, or make a new one." false)
    ]
]

stop-command: does [
    case [
        sharing/joined [stop-open-app]
        workbench/running? [send-command [stop-app]]
        workbench/packaging? [send-command [stop-packaging]]
    ]
]

show-app-state: func [message] [
    workbench/running?: not none? find [starting running paused awaiting-browser] message/2
    workbench/paused: none
    if workbench/remote? [
        debugger/connection: all [workbench/running? message/2 <> 'starting 'remote]
        debugger/is-stopped: message/2 = 'paused
        unless debugger/is-stopped [show-pause-tools false]
        if message/2 = 'running [debugger/when-going-on]
    ]
    switch message/2 [
        starting [tell-status "Running: a save starts it again"]
        running [if workbench/remote? [tell-status "Running"]]
        paused [
            workbench/paused: message
            unless workbench/opening? [show-pause message]
        ]
        ended failed [
            forget-stop
            tell-status either message/2 = 'failed ["Failed: the output says why"] [message/4]
        ]
    ]
]

show-pause: func [message /local reason] [
    if workbench/remote? [show-workbench-pause message exit]
    reason: find message 'reason
    debugger/when-stopped switch/default reason/2 [
        error ["exception"]
        request ["pause"]
        start ["entry"]
    ] [form reason/2] reason/3
]

forget-stop: does [
    workbench/line: none
    workbench/call: none
    clear workbench/calls
    clear workbench/values
    workbench/value: none
    show-list 'calls copy []
    show-list 'values copy []
    if workbench/remote? [show-pause-tools false]
    show-source
]

show-calls: func [frames [block!]] [
    workbench/calls: frames
    show-list 'calls collect [
        foreach frame frames [keep ajoin [frame/2 "  " frame/3 ":" frame/4]]
    ]
    unless empty? frames [choose-call 1]
]

choose-call: func [number [integer!] /local frame] [
    unless frame: pick workbench/calls number [exit]
    workbench/call: frame/1
    choose-row 'calls number
    unless empty? frame/3 [
        either all [workbench/remote? frame/3 <> workbench/file] [
            show-file/at frame/3 frame/4
        ] [
            if frame/3 <> workbench/file [show-file frame/3]
            workbench/line: frame/4
            show-source
        ]
    ]
    show-values frame/1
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
            keep ajoin [
                append/dup copy "" "  " row/depth
                case [row/parts = 0 ["  "] row/is-open ["- "] true ["+ "]]
                row/name
                either row/value [ajoin [": " replace/all copy row/value #"^/" #" "]] [""]
            ]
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

find-call: func [id [integer!] /local at] [
    at: workbench/calls
    while [not tail? at] [
        if at/1/1 = id [return at]
        at: next at
    ]
    head at
]

click-line: func [line [integer!] /local action] [
    action: either breakpoint-at line ['clear-breakpoints] ['set-breakpoint]
    workbench/line: line
    send-request reduce [action workbench/file line]
]

describe-line: does [
    unless workbench/line [tell-user "Click a line first." exit]
    send-request line-breakpoint-request workbench/file workbench/line
        get-face face-of 'condition get-face face-of 'message
]

line-breakpoint-request: func [file line condition message /local request] [
    request: reduce ['set-breakpoint file line]
    unless empty? condition [append request reduce ['condition condition]]
    unless empty? message [append request reduce ['message message]]
    request
]

evaluate-typed: func [/local source] [
    source: copy get-face face-of 'source-typed
    if empty? source [exit]
    unless debugger/connection [
        tell-user "Run the app with Debug chosen, and stop it at a line."
        exit
    ]
    say-line join ">> " source
    either workbench/remote? [
        send-request/then reduce ['evaluate-code source 'target 'app 'call any [workbench/call 1]] func [answer] [
            if select answer 'output [say select answer 'output]
            say-line join "== " answer/2
            if workbench/call [show-values workbench/call]
        ]
    ] [
        debugger/evaluate source any [workbench/call 0] func [body] [
            say-line join "== " body/result
            if workbench/call [show-values workbench/call]
        ]
    ]
    set-face face-of 'source-typed ""
]

go-on: func [action [word!]] [if debugger/is-stopped [send-request reduce [action]]]

choose-errors: does [
    if workbench/folder [
        ask-service reduce ['pause-on-errors either is-chosen 'every-error ['every] ['uncaught]]
    ]
]

tell-debugging: does [
    tell-status either sharing/joined ["Debugging the app that was open"] ["Debugging: a save starts it again"]
]

show-stop: func [reason [string!] text [string! none!]] [
    sharing/held-since: none
    sharing/is-pause-wanted: false
    sharing/is-stop-shown: true
    tell-status ajoin [
        "Stopped: " reason
        either any [none? text empty? text] [""] [join ", " text]
    ]
    send-request [list-calls]
]

ask-to-pause: does [
    unless debugger/connection [exit]
    sharing/is-pause-wanted: true
    send-request [pause]
]

debugger/when-ready: does [tell-debugging]

debugger/when-stopped: func [reason text] [
    either all [reason = "pause" not sharing/is-pause-wanted] [
        sharing/held-since: now/precise
    ] [show-stop reason text]
]

debugger/when-going-on: does [
    sharing/held-since: none
    unless sharing/is-stop-shown [exit]
    sharing/is-stop-shown: false
    if debugger/connection [tell-debugging]
    forget-stop
]

debugger/when-lost: does [
    sharing/is-pause-wanted: false
    sharing/is-stop-shown: false
    sharing/held-since: none
    if sharing/joined [
        let-go-of-open-app
        tell-status "The app is no longer open"
    ]
    forget-stop
]

debugger/when-refused: func [why] [say-line any [why "The debugger refused."]]

list-sizes: [
    recent-list 300x60 300x60
    app-list 400x110 520x110
    file-list 170x220 170x3000
    source-list 640x220 4000x3000
    code-file-list 145x190 145x3000
    code-source-list 420x190 4000x3000
    paused-list 230x75 230x3000
    call-list 280x120 280x3000
    value-list 530x120 4000x3000
    output-list 820x142 4000x3000
    result-list 540x142 4000x3000
]

make-styles: does [
    load-gui
    foreach [name size most] list-sizes [
        box: to word! join name "-box"
        stylize compose/deep [
            (to set-word! box) text-list-box [
                facets: [text-style: 'code rich-list-items: (name = 'code-source-list)]
                faced: [text-style: 'code size: (size - 20x0) max-size: (most - 20x0)]
            ]
            (to set-word! name) text-list [
                faced: [max-size: (most)]
                content: [
                    (box) :list-data
                    scroller
                ]
            ]
        ]
    ]
]

lay-out-window: does [
    compose/deep [
        group 2 [
            panel 1 [
                title "The app"
                folder: info "No app is open"
                group [
                    new-app: button "New..." do [ask-for-new]
                    button "Open..." do [ask-to-open]
                ]
                text "Opened before"
                recent: recent-list do [open-recent value]
                title "Run"
                group 2 [
                    in-window: radio "Window" on
                    on-page: radio "Page, run here"
                    in-browser: radio "Browser"
                    on-android: radio "Android"
                    on-ios: radio "iOS simulator"
                ]
                group 4 [
                    text 50x20 "Device" options [valign: 'middle max-size: 50x20]
                    device: field options [size: 100x56 max-size: 100x56]
                    text 30x20 "Port" options [valign: 'middle max-size: 30x20]
                    port: field options [size: 80x56 max-size: 80x56]
                ]
                group [
                    run: button "Run" do [start-run]
                    stop: button "Stop" do [stop-command]
                ]
                (lay-out-package)
            ] options [min-size: 340x100 max-size: 340x2000]
            group 1 [
                (lay-out-debug [group 2 [
                    status: info "Ready"
                    every-error: check "Stop at every error" do [choose-errors]
                ]])
                group 3 [
                    on-output: radio "Output" on do [choose-part 'output-part]
                    on-tests: radio "Tests" do [choose-part 'tests-part]
                    on-llm: radio "AI" do [choose-part 'llm-part]
                ]
                under: group 1 [
                    group 1 [output: output-list]
                ]
            ]
        ]
    ]
]

lay-out-package: func [/with-details] [
    compose [
        (either with-details [[]] [[title "Package"]])
        group 3 [
            for-linux: check "Linux"
            for-mac: check "Mac"
            for-windows: check "Windows"
            for-web: check "Web"
            for-android: check "Android"
            for-ios: check "iOS"
            as-service: check "Service"
            as-release: check "Release"
        ]
        (either with-details [[
            label "App requirements"
            package-checks: output-list options [size: 520x96]
        ]] [[]])
        package: button "Package" do [start-package]
        (either with-details [[
            label "Files made"
            package-files: output-list options [size: 520x105]
        ]] [[]])
    ]
]

lay-out-debug: func [settings-line [block!]] [
    compose [
        group [
            go: button "Continue" do [go-on 'resume]
            pause: button "Pause" do [ask-to-pause]
            over: button "Step over" do [go-on 'step-over]
            into: button "Step into" do [go-on 'step-into]
            out: button "Step out" do [go-on 'step-out]
            again: button "Restart" do [
                either workbench/remote? [send-command [restart-app]] [debugger/start-again]
            ]
        ]
        (settings-line)
        group 2 [
            files: file-list do [choose-file value]
            source: source-list do [if value [click-line value]]
        ]
        group [
            label "Stop only if" options [valign: 'middle] condition: field
            label "Or print" options [valign: 'middle] message: field
            describe: button "Set" do [describe-line]
        ]
        group 2 [
            calls: call-list do [if value [choose-call value]]
            values: value-list do [choose-value value]
        ]
        group [
            new-value: field
            change: button "Change value" do [change-value]
            source-typed: field do [evaluate-typed]
            evaluate: button "Evaluate" do [evaluate-typed]
        ]
    ]
]

lay-out-tests: does [
    [
        group 2 [
            group 1 [
                group [
                    run-tests: button "Run tests" do [start-tests]
                    end-tests: button "Stop" do [stop-tests]
                ]
                test-on-save: check "On each save" do [if value [start-tests]]
            ] options [max-size: 270x130]
            test-list: result-list do [if value [choose-test value]]
        ]
    ]
]

lay-out-llm: does [
    [
        group 2 [
            group 3 [
                let-llm: check "Allow AI" do [choose-for-llm]
                let-run: check "Run it" do [choose-for-llm-if-on]
                let-debug: check "Debug it" do [choose-for-llm-if-on]
                let-code: check "Run code" do [choose-for-llm-if-on]
                let-use: check "Use it" do [choose-for-llm-if-on]
                let-test: check "Test it" do [choose-for-llm-if-on]
                let-package: check "Package" do [choose-for-llm-if-on]
            ] options [max-size: 330x144]
            llm-work: result-list
        ]
    ]
]

choose-for-llm-if-on: does [
    if is-chosen 'let-llm [choose-for-llm]
]

part-of-switch: [on-output output-part on-tests tests-part on-llm llm-part]

make-parts: does [
    workbench/parts: make map! reduce [
        'output-part first select face-of 'under 'faces
        'tests-part make-panel 'group lay-out-tests none
        'llm-part make-panel 'group lay-out-llm none
    ]
]

choose-part: func [name [word!] /local under part] [
    foreach [switch-name part-name] part-of-switch [
        set-face face-of switch-name part-name = name
    ]
    under: face-of 'under
    part: workbench/parts/:name
    if same? part first under/faces [exit]
    unless workbench/size-left = under/gob/size [workbench/room: under/gob/size]
    under/gob/size: workbench/room
    switch-panel under part none
    workbench/size-left: under/gob/size
]

choose-file: func [number [integer! none!]] [
    if number [show-file pick workbench/files number]
]

open-recent: func [number [integer! none!] /local app] [
    if all [number app: pick workbench/recent number] [open-app app/1]
]

ask-to-open: func [/local folder] [
    if workbench/remote? [browse-service-folders exit]
    if folder: ask-for-folder "Which app?" [open-app folder]
]

new-platform-boxes: [new-linux new-mac new-windows new-web new-android new-ios]

ask-for-new: does [
    if workbench/dialog [exit]
    workbench/dialog: view/no-wait/options [
        title "A new app"
        group 2 [
            label "Folder" options [valign: 'middle] new-place: field options [size: 360x56]
            label "Title" options [valign: 'middle] new-title: field
            label "Id" options [valign: 'middle] new-id: field
        ]
        choose-place: button "Choose the folder..." do [choose-new-place]
        group 3 [
            new-linux: check "Linux" on
            new-mac: check "Mac" on
            new-windows: check "Windows" on
            new-web: check "Web"
            new-android: check "Android"
            new-ios: check "iOS"
        ]
        group [
            make-it: button "Make it" do [make-asked-for]
            cancel: button "Cancel" do [close-dialog]
        ]
    ] [title: "A new app"]
]

in-dialog: func [name [word!]] [get-panel-var workbench/dialog name]

close-dialog: does [
    if workbench/dialog [unview workbench/dialog]
    workbench/dialog: none
]

choose-new-place: func [/local folder] [
    if workbench/browser? [focus in-dialog 'new-place exit]
    if folder: ask-for-folder "Where is the new app to be written?" [
        set-face in-dialog 'new-place to-local-file folder
    ]
]

make-asked-for: func [/local place platforms] [
    place: trim copy get-face in-dialog 'new-place
    if empty? place [
        tell-user "Say which folder the new app goes in."
        exit
    ]
    platforms: collect [
        repeat at length? new-platform-boxes [
            if get-face in-dialog new-platform-boxes/:at [keep platform-switches/:at]
        ]
    ]
    if empty? platforms [
        tell-user "Tick at least one platform."
        exit
    ]
    if start-new dirize clean-path to-rebol-file place
        copy get-face in-dialog 'new-title
        copy get-face in-dialog 'new-id
        platforms [close-dialog]
]

is-shown: func [window [gob! none!]] [
    true? all [window find system/view/screen-gob window]
]

open-owner-workbench: func [given-tools [file! none!] folder [file! none!] /reopen /local opened] [
    do %owner-link.reb
    opened: owner-link/connect
    if string? opened [print opened quit/return 1]
    workbench/reopen-recent?: true? all [reopen none? folder]
    open-window/through given-tools folder
    run-window
]

open-window: func [given-tools [file! none!] /through folder [file! none!] /browser] [
    make-styles
    workbench/browser?: true? browser
    workbench/remote?: true? any [through browser]
    either browser [
        do %owner-link.reb
        do %browser-controls.reb
    ] [
        workbench/tools: find-tools given-tools
        workbench/java: find-java
    ]
    if workbench/remote? [
        do %service-folders.reb
        do %workbench-layout.reb
        do %workbench-changes.reb
        do %workbench-debug.reb
        do %workbench-source.reb
        do %workbench-package.reb
    ]
    workbench/window: view/no-wait/options either workbench/remote? [
        lay-out-workbench either browser [browser-connection-controls] [[]]
    ] [lay-out-window] [title: "JEBOL Devtools"]
    workbench/is-open: true
    either workbench/remote? [
        make-workbench-pages
        listen-for-debugger-shortcuts
    ] [make-parts]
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
    show-ai-settings
    either workbench/remote? [
        owner-link/deliver :receive-message
    ] [workbench/client: service/connect "Window" 'all :receive-message]
    either folder [open-app folder] [
        unless any [workbench/remote? empty? workbench/recent] [open-recent 1]
    ]
]

take-turn: func ["Handles what has happened in the window, the command and the debugger."] [
    either all [workbench/remote? owner-link/socket] [
        wait [gui-event-port owner-link/socket 0.1]
        owner-link/deliver :receive-message
        if owner-link/lost? [
            either workbench/browser? [
                owner-link/disconnect
                clear-browser-app
                set-face face-of 'browser-service "Disconnected. Connect again to continue."
            ] [
                if workbench/paused [
                    workbench/paused: none
                    debugger/is-stopped: false
                    forget-stop
                ]
                tell-status "The dev tools' service is disconnected."
            ]
        ]
    ] [wait [gui-event-port 0.1]]
    unless is-shown workbench/window [
        workbench/is-open: false
        debugger/in-view?: false
        if workbench/browser? [close-browser-connection]
        either workbench/remote? [
            keep-debugger-shortcuts
            owner-link/disconnect
        ] [service/disconnect workbench/client]
    ]
    unless is-shown workbench/dialog [workbench/dialog: none]
    if workbench/is-open [
        unless workbench/remote? [commands/poll]
        show-lasting-pause
        if 0:00:00.5 < difference now/precise workbench/looked-at [
            watch-files
            unless workbench/remote? [watch-ai-settings]
            unless workbench/remote? [look-for-open-app]
            workbench/looked-at: now/precise
        ]
        show-now
    ]
]

run-window: does [
    while [workbench/is-open] [take-turn]
]
