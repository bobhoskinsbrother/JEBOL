Rebol [title: "The browser workbench's connection to a service"]

do %browser-connections.reb

browser-connection-controls: does [
    [
        browser-service: text "No service is connected." options [size: 200x48]
        change-service: outline-button "Service URL" do [open-browser-connection]
    ]
]

open-browser-connection: does [
    if is-shown browser-connections/window [exit]
    browser-connections/window: view-dialog "Connect to a service" [
        title "Connect to a service"
        text "Service URL"
        service-url: short-field options [size: 480x40] do [connect-to-service]
        connection-status: text "Enter the service's WebSocket URL." options [size: 480x20]
        text "Connection history"
        service-history: folder-list do [choose-service value]
        group [
            connect-service: button "Connect" do [connect-to-service]
            outline-button "Cancel" do [close-browser-connection]
        ]
    ]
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
    workbench/folder: workbench/title: workbench/file: workbench/entry: workbench/paused: none
    workbench/source-request: workbench/breakpoint-editor: workbench/answer: none
    workbench/running?: workbench/attached?: workbench/packaging?: workbench/files-changed?: false
    workbench/opening?: workbench/creating?: workbench/created?: false
    foreach items reduce [
        workbench/recent workbench/files workbench/source workbench/source-rows workbench/breakpoints
        workbench/pending workbench/ai-work service-folders/rows
    ] [clear items]
    service-folders/path: %/
    workbench/printed: copy/deep [""]
    forget-stop
    reset-package-page []
    foreach name [files source] [show-list name []]
    show-recent-apps
    show-ai-work
    foreach name [new-value source-typed] [set-face face-of name ""]
    show-output
    show-changed-files copy []
    show-ai-permissions false copy ability-words
    set-face face-of 'app-name "JEBOL"
    show-only 'new-app-card [new-form]
    show-workbench-tabs
    set-face face-of 'browser-service "No service is connected."
    tell-state "No service is connected." 'idle
    tell-notice ""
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
    set-face face-of 'browser-service either browser-connections/remember chosen/1 chosen/2 [
        "Connected"
    ] ["Connected. The browser could not save this address."]
    close-browser-connection
    tell-state "Choose an app." 'idle
    owner-link/deliver :receive-message
]
