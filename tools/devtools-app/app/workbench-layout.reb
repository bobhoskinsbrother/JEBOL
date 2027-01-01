Rebol [title: "The workbench's styles, header and tabs"]

place-names: ["Window" "Page" "Browser" "Android" "iOS simulator"]
places: [window page browser android ios]

page-names: [start ai code package]
page-titles: ["Start" "Build with AI" "Code & debug" "Package"]
page-faces: [start-page ai-page code-page package-page]

sized-by-their-texts: [button outline-button check switch drop-down]

list-sizes: [
    app-list compact-list 330x182 4000x3000
    folder-list compact-list 480x218 480x3000
    file-list compact-list 180x146 180x3000
    source-list code-list 370x146 4000x3000
    call-list code-list 270x48 270x3000
    value-list code-list 270x70 270x3000
    output-list code-list 370x92 4000x3000
    work-list compact-list 330x182 4000x3000
    settings-list code-list 420x180 4000x180
    check-list code-list 330x92 4000x3000
]

make-styles: func [/local box parent-box] [
    load-gui
    stylize [
        short-field: field [facets: [size: 200x40 min-size: 80x40 max-size: 2000x40]]
    ]
    foreach [name parent size most] list-sizes [
        box: to word! join name "-box"
        parent-box: to word! join parent "-box"
        stylize compose/deep [
            (to set-word! box) (parent-box) [
                faced: [size: (size - 20x0) max-size: (most - 20x0)]
            ]
            (to set-word! name) (parent) [
                faced: [max-size: (most)]
                content: [
                    (box) :list-data
                    scroller
                ]
            ]
        ]
    ]
]

lay-out-mark: func ["The O of JEBOL's logo, in the colour of the look's text." /local ink] [
    ink: select either 'material-dark = current-look [
        material-scheme/dark 0.120.215
    ] [material-scheme 0.120.215] 'on-surface
    compose/deep [
        drawing [
            pen (ink)
            line-width 5
            fill-pen false
            circle 16x20 11
            pen false
            fill-pen (ink)
            circle 16x20 5
        ] options [size: 32x40]
    ]
]

lay-out-workbench: func [connection-controls [block!]] [
    compose/deep/only [
        group 1 [
            group [
                group (append lay-out-mark [
                    app-name: title "JEBOL" options [size: 170x36]
                    status: status-text "Choose an app." options [size: 330x40]
                ])
                run-controls: group [
                    run-in: text "Run in" options [size: 48x40]
                    run-place: drop-down (place-names) do [choose-run-place value]
                    run-port-label: text "Port" options [size: 32x40]
                    run-port: short-field options [size: 80x40]
                    run-device-label: text "Device" options [size: 48x40]
                    run-device: short-field options [size: 130x40]
                    run-next: button "Run" do [start-run]
                    run: outline-button "Run" do [start-run]
                    stop: outline-button "Stop" do [stop-command]
                ]
            ]
            page-row: group (append copy [
                pages: tab-bar ["Start"] do [show-workbench-page pick page-names value]
                notice: text "" options [size: 260x48]
            ] connection-controls)
            tab-body: group 1 [
                start-page: group (lay-out-start)
                ai-page: group (lay-out-build-with-ai)
                code-page: group 1 (lay-out-code)
                package-page: group (lay-out-package)
            ]
        ]
        when [load] do [prepare-workbench context? 'status]
    ]
]

show-workbench: does [
    make-styles
    workbench/window: view/no-wait/options lay-out-workbench either workbench/browser? [
        browser-connection-controls
    ] [[]] [title: "JEBOL Devtools" size: 1100x760]
    workbench/is-open: true
    listen-for-debugger-shortcuts
]

prepare-workbench: func [names [object!]] [
    workbench/names: names
    keep-natural-widths top-panel
    foreach name [notice ai-folder] [set-facet face-of name 'max-size 2000x48]
    let-lists-grow top-panel
    foreach [holder shown] [
        new-app-card [new-form]
        abilities-card []
        activity-card [activity-title llm-work]
        tab-body [start-page]
        versions []
    ] [show-only holder shown]
    show-code-files
    show-recent-apps
    show-ai-work
    show-ai-permissions false copy ability-words
    show-run-controls
    tell-notice ""
    recollect-sizes top-panel
    resize-panel top-panel get-facet top-panel 'size
]

top-panel: has [gob] [
    gob: get in face-of 'tab-body 'gob
    while [all [gob/parent object? gob/parent/data 'window <> select gob/parent/data 'style]] [gob: gob/parent]
    gob/data
]

keep-natural-widths: func ["Keeps the faces of a panel that have a width of their own at that width." panel [object!]] [
    foreach face panel/faces [
        case [
            find list-sizes face/style []
            select face 'faces [keep-natural-widths face]
            true [keep-natural-width face]
        ]
    ]
]

keep-natural-width: func [face [object!]] [
    if any [
        find sized-by-their-texts face/style
        (get-facet face 'size) <> select select style-of face 'facets 'size
    ] [set-facet face 'max-size get-facet face 'size]
]

let-lists-grow: func [
    "Lets a panel grow as far as the lists in it can, and returns how far that is."
    panel [object!]
    /local most
] [
    most: 0x0
    foreach face panel/faces [
        most: max most case [
            find list-sizes face/style [get-facet face 'max-size]
            select face 'faces [let-lists-grow face]
            true [0x0]
        ]
    ]
    if most/y < 3000 [return 0x0]
    set-facet panel 'max-size most + (2 * get-facet panel 'margin)
    most
]

name-tabs: func ["Gives a tab bar its tabs, and only the room they take." name [word!] titles [block!] /local face] [
    face: face-of name
    set-face/field face titles 'list
    set-facet face 'max-size face/facets/size
]

view-dialog: func ["Opens a window over the workbench's, and returns it." title [string!] layout [block!] /local window] [
    window: view/no-wait/options layout reduce ['title title]
    keep-natural-widths window/1/data
    let-lists-grow window/1/data
    lay-out-window window
    window
]

show-list: func [name [word!] rows [block!]] [
    set-face/list face-of name reduce ['list rows 'value none]
]

scroll-room: func ["Returns how much of a list's rows does not fit in it, in pixels." list [object!] /local box] [
    box: list/faces/1
    max 0 box/gob/1/size/y - box/gob/size/y
]

scroll-to-place: func [list [object!] place [number!] /local room] [
    room: scroll-room list
    if room > 0 [
        set-face list/faces/2 to percent! (max 0 min room place) / room
        do-style list/faces/1 'on-scroll list/faces/2
    ]
]

show-list-in-place: func [
    "Shows a list's rows where the list is being read."
    name [word!] rows [block!]
    /follow "Shows their end if the end was in view."
    /dropped gone [integer!] "This many rows have been taken from the front."
    /local list box place row-high at-end?
] [
    list: face-of name
    box: list/faces/1
    row-high: box/facets/row-size/y
    place: negate box/gob/1/offset/y
    at-end?: place + row-high >= scroll-room list
    show-list name rows
    scroll-to-place list case [
        all [follow at-end?] [scroll-room list]
        dropped [place - (gone * row-high)]
        true [place]
    ]
]

wrap-from: func [
    "Breaks a log's lines into rows from one line on, and keeps the rows of the lines before it."
    rows [block!] lines [block!] at [integer!] wrap [any-function!] width [integer!]
] [
    clear skip rows at - 1
    foreach line skip lines at - 1 [append/only rows wrap line width]
]

drop-oldest: func [
    "Keeps the newest lines of a log, and returns how many rows went with the others."
    lines [block!] rows [block!] most [integer!] /local excess gone
] [
    excess: (length? lines) - most
    if excess <= 0 [return 0]
    gone: 0
    foreach parts copy/part rows excess [gone: gone + length? parts]
    remove/part lines excess
    remove/part rows excess
    gone
]

join-rows: func [rows [block!]] [collect [foreach parts rows [keep parts]]]

choose-row: func [name [word!] row [integer! none!] /in-place /local box] [
    set-face face-of name row
    box: first select face-of name 'faces
    if row [
        append box/state/selected row
        do-style box 'on-update none
        unless in-place [bring-into-view face-of name row]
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

columns-of: func [name [word!] /local box size] [
    box: first select face-of name 'faces
    size: face-char-size? box
    to integer! box/gob/size/x - 24 / max 1 size/x
]

are-the-same-faces: func [these [block!] those [block!]] [
    unless equal? length? these length? those [return false]
    repeat at length? these [
        unless same? these/:at those/:at [return false]
    ]
    true
]

show-only: func [
    "Shows these faces of a panel, and leaves its others out of the layout."
    holder [word!] names [block!]
    /local panel shown face
] [
    panel: face-of holder
    unless select panel 'members [extend panel 'members copy panel/faces]
    shown: collect [
        foreach face panel/members [if find names select face 'name [keep face]]
    ]
    if are-the-same-faces shown panel/faces [exit]
    panel/faces: shown
    clear panel/gob
    foreach face shown [append panel/gob face/gob]
    if zero? get-facet panel 'columns [panel/grid/cols: max 1 length? shown]
    lay-out-again
]

lay-out-again: does [if workbench/window [lay-out-window workbench/window]]

lay-out-window: func [window [gob!]] [
    recollect-sizes window/1/data
    do-style window/data 'on-resize window/size
    show window
]

fit-window: func ["Folds the parts at the sides when the window has become too narrow for them." /local small?] [
    if workbench/size-laid-out = workbench/window/size [exit]
    small?: 'expanded <> size-class? workbench/window
    unless small? = workbench/small? [
        workbench/small?: small?
        workbench/files-folded?: workbench/paused-folded?: small?
        show-code-rails
    ]
    workbench/size-laid-out: workbench/window/size
    show-output
    show-ai-work
]

show-workbench-page: func [page [word!] /local number] [
    if all [page <> 'start not workbench/folder] [exit]
    workbench/page: page
    number: index? find page-names page
    set-face face-of 'pages number
    show-only 'tab-body reduce [page-faces/:number]
    show-run-controls
    if page = 'package [check-package-page]
    switch page [code [show-output] ai [show-ai-work]]
    keep-debugger-shortcuts
]

show-workbench-tabs: does [
    name-tabs 'pages either workbench/folder [page-titles] [copy/part page-titles 1]
    show-workbench-page either workbench/folder [workbench/page] ['start]
]

choose-run-place: func [number [integer!]] [
    workbench/place: places/:number
    show-run-controls
]

show-run-controls: does [
    show-only 'run-controls collect [
        if workbench/folder [
            keep [run-in run-place]
            if find [page browser] workbench/place [keep [run-port-label run-port]]
            if find [android ios] workbench/place [keep [run-device-label run-device]]
            unless workbench/running? [keep either workbench/page = 'code ['run-next] ['run]]
            if any [workbench/running? workbench/packaging?] [keep 'stop]
        ]
    ]
    show-run-tools
]
