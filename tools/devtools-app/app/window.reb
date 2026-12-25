Rebol [title: "The dev tools' window"]

do %tools.reb
do %debug.reb
do %together.reb
do %tests.reb

platform-names: ["Linux" "Mac" "Windows" "Web" "Android" "iOS"]
place-names: ["In a window" "On a page" "In the browser" "On Android" "In iOS's simulator"]
places: [window page browser android ios]

most-remembered: 8
most-lines: 2000

workbench: make object! [
    window: none
    dialog: none
    java: none
    tools: none
    folder: none
    file: none
    kind: none
    new-folder: none
    line: none
    files: copy []
    seen: copy []
    looked-at: now/precise
    source: copy []
    printed: copy [""]
    calls: copy []
    call: none
    values: copy []
    value: none
    is-open: false
    parts: make map! []
    room: none
    size-left: none
]

ask-for-folder: func [title [string!]] [request-dir/title title]
tell-user: func [text [string!]] [say text]

face-of: func [name [word!] /local names found] [
    foreach part values-of workbench/parts [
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

is-app: func [folder [file!]] [exists? folder/app.reb]

open-app: func [folder [file!]] [
    folder: dirize clean-path folder
    unless is-app folder [
        tell-user ajoin ["There is no app.reb in " to-local-file folder ", so it is not an app's folder."]
        return false
    ]
    let-go-of-open-app
    sharing/given-up: none
    workbench/folder: folder
    sharing/settings-seen: none
    show-ai-settings
    remember-folder folder
    set-face face-of 'folder shorten-path to-local-file folder
    list-files
    workbench/seen: note-files
    show-file find-entry
    tell-status "Ready"
    true
]

longest-path-shown: 30

shorten-path: func ["Returns the end of a path that is too long to show." path [string!]] [
    either longest-path-shown < length? path [
        join "..." skip tail path 3 - longest-path-shown
    ] [path]
]

remember-folder: func [folder [file!]] [
    settings/folders: head insert exclude settings/folders reduce [folder] folder
    clear skip settings/folders most-remembered
    keep-settings
    show-recent
]

show-recent: func [/local rows] [
    remove-each folder settings/folders [not is-app folder]
    rows: collect [foreach folder settings/folders [keep to string! last split-path folder]]
    show-list 'recent rows
]

find-entry: func [/local declared entry] [
    declared: attempt [load/all workbench/folder/app.reb]
    entry: any [all [declared select declared to set-word! 'entry] %main.reb]
    either find workbench/files entry [entry] [first workbench/files]
]

left-out: [%build/ %.git/ %.gradle/ %node_modules/]

find-files: func [/local walk] [
    clear workbench/files
    walk: func [under [file!] /local names path] [
        names: sort any [attempt [read workbench/folder/:under] copy []]
        foreach name names [
            path: join under name
            either dir? name [
                unless find left-out name [walk path]
            ] [
                if find [%.reb %.r3 %.r] suffix? name [append workbench/files path]
            ]
        ]
    ]
    walk %""
]

list-files: does [
    find-files
    show-list 'files collect [foreach file workbench/files [keep to string! file]]
]

show-file: func [file [file! none!]] [
    unless file [exit]
    workbench/file: file
    workbench/line: none
    workbench/source: read-lines workbench/folder/:file
    choose-row 'files index? find workbench/files file
    show-source
]

read-lines: func [file [file!]] [
    any [attempt [split replace/all read/string file "^-" "    " #"^/"] copy []]
]

note-files: func ["Returns each script with when it was saved and its size."] [
    collect [
        foreach file workbench/files [
            keep file
            keep/only attempt [query workbench/folder/:file [date size]]
        ]
    ]
]

watch-files: func ["Shows what was saved, added or deleted since the last time." /local before] [
    unless workbench/folder [exit]
    before: workbench/seen
    find-files
    workbench/seen: note-files
    if before = workbench/seen [exit]
    if is-chosen 'test-on-save [start-tests]
    show-list 'files collect [foreach file workbench/files [keep to string! file]]
    unless find workbench/files workbench/file [
        show-file find-entry
        exit
    ]
    choose-row 'files index? find workbench/files workbench/file
    workbench/source: read-lines workbench/folder/(workbench/file)
    show-source
]

digit-wide-space: #"^(2007)"

pad-number: func [number [integer!] /local text] [
    text: form number
    insert/dup text digit-wide-space 4 - length? text
    text
]

mark-line: func ["Returns the mark a line's breakpoint has." line [integer!] /local at] [
    at: debugger/has-breakpoint workbench/folder/(workbench/file) line
    case [
        not at [digit-wide-space]
        not at/3 [#"?"]
        any [at/5 at/6] [#"+"]
        true [#"*"]
    ]
]

show-source: func [/local rows line] [
    unless workbench/file [exit]
    rows: collect [
        repeat line length? workbench/source [
            keep ajoin [mark-line line " " pad-number line "  " workbench/source/:line]
        ]
    ]
    show-list 'source rows
    if workbench/line [choose-row 'source workbench/line]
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
    if home: ask-for-folder "Where is the JDK?" [
        home: dirize home
        foreach each reduce [home join home %Contents/Home/] [
            if all [read-java-version each oldest-java <= read-java-version each] [
                settings/java: each
                keep-settings
                return workbench/java: each
            ]
        ]
        tell-user ajoin [to-local-file home " is not a JDK of " oldest-java " or later."]
    ]
    none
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

start-command: func [kind [word!] words [block!]] [
    if command/is-running [
        tell-user "One command runs at a time. Stop the one that runs first."
        return false
    ]
    unless has-tools [return false]
    workbench/kind: kind
    say-line write-command-line words
    command/start workbench/java workbench/tools words
    tell-status pick ["Making the app" "Running: a save starts it again" "Packaging"] index? find [new run package] kind
    true
]

start-new: func [folder [file!] title [string! none!] id [string! none!] platforms [block!]] [
    workbench/new-folder: folder
    start-command 'new make-new-words make map! reduce [
        'folder folder 'title title 'id id 'platforms platforms
    ]
]

chosen-place: func [/local at] [
    repeat at length? places [
        if is-chosen pick [in-window on-page in-browser on-android on-ios] at [return places/:at]
    ]
    'window
]

start-run: func [] [
    unless has-app [exit]
    if sharing/joined [
        tell-user "The app is open already. Stop it first to run it another way."
        exit
    ]
    start-command 'run make-run-words make map! reduce [
        'folder workbench/folder
        'place chosen-place
        'device get-face face-of 'device
        'port get-face face-of 'port
        'debugged is-chosen 'debugged
    ]
]

start-package: func [] [
    unless has-app [exit]
    start-command 'package make-package-words make map! reduce [
        'folder workbench/folder
        'platforms list-chosen-platforms [for-linux for-mac for-windows for-web for-android for-ios]
        'service is-chosen 'as-service
        'release is-chosen 'as-release
    ]
]

has-app: does [
    any [
        workbench/folder
        (tell-user "Open an app first, or make a new one." false)
    ]
]

stop-command: does [
    stop-open-app
    if command/is-running [
        command/stop
        debugger/lose
        end-command
    ]
]

end-command: func [] [
    forget-stop
    tell-status case [
        command/ended = 'stopped ["Stopped"]
        command/ended = 0 ["Done"]
        true ["Failed: the output says why"]
    ]
    if all [workbench/kind = 'new command/ended = 0] [open-app workbench/new-folder]
]

look-at-command: func [/local text port] [
    unless command/is-running [exit]
    text: command/look
    unless empty? text [say text]
    if all [
        parse text [thru "Debugging at 127.0.0.1:" copy port some digits to end]
        not debugger/connection
    ] [
        debugger/connect to integer! port
    ]
    if command/ended [end-command]
]

forget-stop: does [
    workbench/line: none
    workbench/call: none
    clear workbench/calls
    clear workbench/values
    workbench/value: none
    show-list 'calls copy []
    show-list 'values copy []
    show-source
]

find-shown-file: func ["Returns a path as one of the open app's files, or none." path [string!] /local full] [
    full: clean-path to-rebol-file path
    foreach file workbench/files [
        if full = clean-path workbench/folder/:file [return file]
    ]
    none
]

show-calls: func [frames [block!]] [
    workbench/calls: frames
    show-list 'calls collect [
        foreach frame frames [keep ajoin [frame/name "  " frame/source/name ":" frame/line]]
    ]
    unless empty? frames [choose-call 1]
]

choose-call: func [number [integer!] /local frame file] [
    unless frame: pick workbench/calls number [exit]
    workbench/call: frame/id
    choose-row 'calls number
    if file: find-shown-file frame/source/path [
        if file <> workbench/file [show-file file]
        workbench/line: frame/line
        show-source
    ]
    show-values frame/id
]

show-values: func [frame [integer!]] [
    clear workbench/values
    workbench/value: none
    debugger/ask-scopes frame func [scopes] [
        foreach scope scopes [
            append/only workbench/values make-value-row 0 none scope/name none scope/variablesReference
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

open-value: closure [number [integer!] /local row] [
    row: workbench/values/:number
    either row/is-open [
        close-value number
        draw-values
    ] [
        debugger/ask-parts row/parts func [parts /local at] [
            unless at: find/only workbench/values row [exit]
            row/is-open: true
            at: next at
            foreach part parts [
                at: insert/only at make-value-row row/depth + 1 row/parts part/name part/value part/variablesReference
            ]
            draw-values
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
    debugger/change-value row/holder row/name get-face face-of 'new-value func [body] [
        choose-call index? find-call workbench/call
    ]
]

find-call: func [id [integer!] /local at] [
    at: workbench/calls
    while [not tail? at] [
        if at/1/id = id [return at]
        at: next at
    ]
    head at
]

click-line: func [line [integer!]] [
    debugger/change-breakpoint workbench/folder/(workbench/file) line
    workbench/line: line
    keep-breakpoints
    show-source
]

describe-line: func [/local condition message] [
    unless workbench/line [
        tell-user "Click a line first."
        exit
    ]
    condition: get-face face-of 'condition
    message: get-face face-of 'message
    debugger/describe-breakpoint workbench/folder/(workbench/file) workbench/line
        all [not empty? condition copy condition]
        all [not empty? message copy message]
    keep-breakpoints
    show-source
]

keep-breakpoints: func [/local kept] [
    kept: copy []
    foreach [path line stands id condition message] debugger/breakpoints [
        append/only kept reduce [path line condition message]
    ]
    settings/breakpoints: kept
    keep-settings
]

bring-back-breakpoints: does [
    foreach kept settings/breakpoints [
        append debugger/breakpoints reduce [kept/1 kept/2 true none kept/3 kept/4]
    ]
]

evaluate-typed: func [/local source] [
    source: copy get-face face-of 'source-typed
    if empty? source [exit]
    unless debugger/connection [
        tell-user "Run the app with Debug chosen, and stop it at a line."
        exit
    ]
    say-line join ">> " source
    debugger/evaluate source any [workbench/call 0] func [body] [
        say-line join "== " body/result
        if workbench/call [show-values workbench/call]
    ]
    set-face face-of 'source-typed ""
]

go-on: func [how [string!]] [if debugger/is-stopped [debugger/go-on how]]

choose-errors: does [
    if debugger/connection [
        debugger/stop-at-errors either is-chosen 'every-error [["uncaught" "every"]] [["uncaught"]]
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
    debugger/ask-calls :show-calls
]

ask-to-pause: does [
    unless debugger/connection [exit]
    sharing/is-pause-wanted: true
    debugger/pause
]

debugger/when-ready: does [choose-errors tell-debugging]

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

debugger/when-breakpoint-moved: func [id stands line /local at] [
    if id [
        at: debugger/breakpoints
        forskip at 6 [
            if at/4 = id [
                at/3: stands
                if line [at/2: line]
            ]
        ]
    ]
    keep-breakpoints
    show-source
]

list-sizes: [
    recent-list 300x60 300x60
    file-list 170x220 170x3000
    source-list 640x220 4000x3000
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
                facets: [text-style: 'code]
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
    [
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
                    debugged: check "Debug it" on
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
                title "Package"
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
                package: button "Package" do [start-package]
            ] options [min-size: 340x100 max-size: 340x2000]
            group 1 [
                group [
                    go: button "Continue" do [go-on "continue"]
                    pause: button "Pause" do [ask-to-pause]
                    over: button "Step over" do [go-on "next"]
                    into: button "Step into" do [go-on "stepIn"]
                    out: button "Step out" do [go-on "stepOut"]
                    again: button "Restart" do [debugger/start-again]
                ]
                group 2 [
                    status: info "Ready"
                    every-error: check "Stop at every error" do [choose-errors]
                ]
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

open-recent: func [number [integer! none!]] [
    if number [open-app pick settings/folders number]
]

ask-to-open: func [/local folder] [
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

open-window: func [given-tools [file! none!]] [
    make-styles
    workbench/tools: find-tools given-tools
    workbench/java: find-java
    workbench/window: view/no-wait/options lay-out-window [title: "JEBOL Devtools"]
    workbench/is-open: true
    make-parts
    show-ai-settings
    bring-back-breakpoints
    show-recent
    unless empty? settings/folders [open-app first settings/folders]
]

take-turn: func ["Handles what has happened in the window, the command and the debugger."] [
    wait [gui-event-port 0.1]
    unless is-shown workbench/window [workbench/is-open: false]
    unless is-shown workbench/dialog [workbench/dialog: none]
    if workbench/is-open [
        look-at-command
        look-at-tests
        look-at-ai-command
        show-lasting-pause
        if 0:00:00.5 < difference now/precise workbench/looked-at [
            watch-files
            watch-ai-settings
            look-for-open-app
            workbench/looked-at: now/precise
        ]
        show-now
    ]
]

run-window: does [
    while [workbench/is-open] [take-turn]
    if command/is-running [command/stop]
    if tests-command/is-running [tests-command/stop]
]
