Rebol [title: "The browser workbench's connection and folder controls"]

do %browser-connections.reb

browser-layout: does [
    compose/deep [
        group 1 [
            group [
                label "Service URL"
                service-url: field options [size: 580x38] do [connect-to-service]
                connect-service: button "Connect" do [connect-to-service]
            ]
            connection-status: info "Enter the service's WebSocket URL."
            text "Connection history"
            service-history: recent-list do [choose-service value]
            (lay-out-window)
        ]
    ]
]

show-service-history: does [
    show-list 'service-history browser-connections/addresses
]

choose-service: func [row [integer! none!]] [
    if row [
        set-face face-of 'service-url pick browser-connections/addresses row
        focus face-of 'service-url
    ]
]

clear-browser-app: does [
    close-dialog
    workbench/folder: workbench/file: workbench/entry: workbench/line: workbench/paused: none
    workbench/call: workbench/value: workbench/answer: none
    workbench/running?: workbench/packaging?: workbench/files-changed?: false
    workbench/opening?: false
    testing/running?: testing/is-wanted-again: false
    debugger/connection: none
    debugger/is-stopped: false
    foreach items reduce [
        workbench/recent workbench/files workbench/source workbench/breakpoints workbench/calls
        workbench/values workbench/pending workbench/awaiting testing/outcomes sharing/work service-folders/rows
    ] [clear items]
    service-folders/path: %/
    sharing/is-work-seen: false
    workbench/printed: copy/deep [""]
    foreach name [recent files source calls values test-list llm-work] [show-list name []]
    foreach name [condition message new-value source-typed] [set-face face-of name ""]
    show-output
    show-ai-permissions false copy []
    set-face face-of 'folder "No app is open"
    tell-status "No service is connected."
]

connect-to-service: func [/local chosen opened] [
    owner-link/disconnect
    clear-browser-app
    chosen: browser-connections/with-key trim copy get-face face-of 'service-url
    if string? chosen [
        set-face face-of 'connection-status chosen
        focus face-of 'service-url
        exit
    ]
    set-face face-of 'connection-status "Connecting..."
    opened: owner-link/connect/at chosen/3
    set-face face-of 'service-url chosen/1
    if string? opened [
        set-face face-of 'connection-status opened
        focus face-of 'service-url
        exit
    ]
    set-face face-of 'connection-status either browser-connections/remember chosen/1 chosen/2 [
        "Connected"
    ] ["Connected. The browser could not save this address."]
    show-service-history
    tell-status "Choose an app."
    owner-link/deliver :receive-message
]

service-folders: make object! [
    path: %/
    rows: copy []
]

list-service-folders: closure [/local folder dialog] [
    folder: dirize to-rebol-file get-face in-dialog 'server-folder
    dialog: workbench/dialog
    send-request/then reduce ['list-dir folder] func [answer] [
        if same? dialog workbench/dialog [show-service-folders folder first answer]
    ]
]

show-service-folders: func [folder rows] [
    service-folders/path: folder
    service-folders/rows: collect [
        foreach row rows [if dir? row/1 [keep/only row]]
    ]
    set-face/list in-dialog 'server-folders reduce [
        'list collect [
            foreach row service-folders/rows [keep either row/3 [row/3] [form row/1]]
        ]
        'value none
    ]
]

choose-server-folder: func [row [integer! none!]] [
    if row [
        set-face in-dialog 'server-folder form join service-folders/path service-folders/rows/:row/1
    ]
]

open-server-folder: does [
    open-app dirize to-rebol-file get-face in-dialog 'server-folder
]

browse-service-folders: does [
    if workbench/dialog [exit]
    if owner-link/lost? [tell-user "Connect to a service first." exit]
    workbench/dialog: view/no-wait/options [
        group 1 [
            label "Folder on the service machine"
            group [
                server-folder: field options [size: 420x38] do [list-service-folders]
                button "List folders" do [list-service-folders]
            ]
            server-folders: file-list do [choose-server-folder value]
            group [
                button "Open" do [open-server-folder]
                button "Cancel" do [close-dialog]
            ]
        ]
    ] [title: "Open an app"]
    set-face in-dialog 'server-folder form any [workbench/folder %/]
    list-service-folders
]
