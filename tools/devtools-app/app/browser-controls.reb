Rebol [title: "The browser workbench's connection and folder controls"]

do %browser-connections.reb

browser-connection-controls: does [
    [
        group [
            browser-service: info "No service is connected." options [size: 320x40]
            toggle "Service URL" do [set-face face false open-browser-connection]
        ]
    ]
]

open-browser-connection: does [
    if is-shown browser-connections/window [exit]
    browser-connections/window: view/no-wait/options [
        group 1 [
            group [
                label "Service URL"
                service-url: field options [size: 580x38] do [connect-to-service]
                connect-service: button "Connect" do [connect-to-service]
            ]
            connection-status: info "Enter the service's WebSocket URL."
            text "Connection history"
            service-history: recent-list do [choose-service value]
        ]
    ] [title: "Connect to a service"]
    set-face face-of 'service-url browser-connections/active-address
    show-service-history
    focus face-of 'service-url
]

close-browser-connection: does [
    if is-shown browser-connections/window [unview browser-connections/window]
    browser-connections/window: none
]

browser-connection-face: func [name /local pane names] [
    all [
        browser-connections/window
        pane: first browser-connections/window/data/faces
        names: select pane 'names
        select names name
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
    workbench/source-request: none
    workbench/breakpoint-editor: none
    workbench/call: workbench/value: workbench/answer: none
    workbench/running?: workbench/packaging?: workbench/files-changed?: false
    workbench/opening?: workbench/creating?: workbench/created?: false
    testing/running?: testing/is-wanted-again: false
    debugger/connection: none
    debugger/is-stopped: false
    foreach items reduce [
        workbench/recent workbench/files workbench/source workbench/source-tones workbench/breakpoints workbench/calls
        workbench/values workbench/pending workbench/awaiting testing/outcomes sharing/work service-folders/rows
    ] [clear items]
    service-folders/path: %/
    sharing/is-work-seen: false
    workbench/printed: copy/deep [""]
    reset-package-page []
    foreach name [files source calls values] [show-list name []]
    update-start-apps
    show-list 'llm-work ["AI activity will appear here."]
    foreach name [new-value source-typed] [set-face face-of name ""]
    show-output
    show-pause-tools false
    show-changed-files copy []
    show-ai-permissions false copy ability-words
    set-face face-of 'folder "No app is open"
    workbench/page: 'start
    mount-workbench-panel 'new-app-content workbench/parts/new-form
    show-workbench-tabs
    set-face face-of 'browser-service "No service is connected."
    tell-status "No service is connected."
]

connect-to-service: func [/at address [string!] /local chosen opened] [
    owner-link/disconnect
    clear-browser-app
    chosen: browser-connections/with-key either at [address] [trim copy get-face face-of 'service-url]
    if string? chosen [
        set-face face-of 'connection-status chosen
        focus face-of 'service-url
        exit
    ]
    set-face face-of 'connection-status "Connecting..."
    opened: owner-link/connect/at chosen/3
    unless at [set-face face-of 'service-url chosen/1]
    if string? opened [
        set-face face-of 'connection-status opened
        focus face-of 'service-url
        exit
    ]
    browser-connections/active-address: chosen/1
    set-face face-of 'browser-service either browser-connections/remember chosen/1 chosen/2 [
        "Connected"
    ] ["Connected. The browser could not save this address."]
    close-browser-connection
    tell-status "Choose an app."
    owner-link/deliver :receive-message
]
