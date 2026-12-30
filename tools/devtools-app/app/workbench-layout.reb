Rebol [title: "The service-backed workbench's layout"]

lay-out-workbench: func [connection-controls [block!]] [
    compose/deep [
        group 1 [
            (connection-controls)
            group [
                text 90x38 "JEBOL" options [max-size: 100x40]
                folder: info "No app is open" options [size: 160x46 max-size: 200x46]
                status: info "Choose an app." options [size: 230x46 max-size: 300x46]
                label "Run in"
                run-place: toggle "Window" do [choose-run-place]
                run: toggle "Run" do [set-face face false start-run]
                stop: toggle "Stop" do [set-face face false stop-command]
            ]
            tab-strip: group 1 [
                group [start-only-tab: toggle "Start" on do [show-workbench-page 'start]]
            ]
            tab-body: group 1 [(lay-out-start)]
        ]
    ]
]

lay-out-start: does [
    compose/deep [
        group 2 [
            panel 1 [
                title "Your apps"
                recent: app-list do [open-recent value]
                open-folder: toggle "Open another folder..." options [size: 230x40] do [set-face face false browse-service-folders]
            ]
            new-app-content: group 1 [(lay-out-new-app)]
        ]
    ]
]

lay-out-new-app: does [
    [
        panel 1 [
            title "New app"
            group [
                label "Name" options [size: 65x40 max-size: 65x40]
                new-title: field options [size: 280x40]
            ]
            group [
                label "Folder" options [size: 65x40 max-size: 65x40]
                new-place: field options [size: 230x40]
                choose-place: toggle "Change" do [set-face face false browse-service-folders/for-new]
            ]
            label "Platforms"
            group 3 [
                new-linux: check "Linux" on
                new-mac: check "Mac" on
                new-windows: check "Windows" on
                new-web: check "Web"
                new-android: check "Android"
                new-ios: check "iOS"
            ]
            make-it: button "Create app" do [create-from-start]
        ]
    ]
]

lay-out-created: does [
    [
        panel 1 [
            created-title: title "Your app is ready."
            group [
                build-it: button "Build it with AI" do [show-workbench-page 'ai]
                write-it: toggle "Write it yourself" do [set-face face false show-workbench-page 'code]
            ]
            toggle "New another app" do [set-face face false mount-workbench-panel 'new-app-content workbench/parts/new-form]
        ]
    ]
]

lay-out-build-with-ai: does [
    [
        group 2 [
            panel 1 [
                title "Build with AI"
                let-llm: toggle "Allow AI" do [choose-for-llm]
                ai-setup: group 1 [group [text "Allow AI to show the connection steps."]]
                permission-toggle: toggle "What AI can do" do [show-ability-choices value]
                permission-content: group 1 [group []]
            ]
            panel 1 [
                title "Activity"
                llm-work: result-list
                ai-changes: group 1 [group []]
            ]
        ]
    ]
]

lay-out-ai-setup: does [
    [
        group 1 [
            title "Connect Claude Code"
            ai-project: text "1. Open Claude Code in the app's folder on the service machine."
            text "2. Add the MCP settings and point them at your tools jar."
            text "3. Reconnect Claude Code."
            mcp-configuration: info-area options [size: 540x150]
            button "Copy MCP settings" do [copy-workbench-text get-face face-of 'mcp-configuration]
            text "Run my app and tell me what it does."
            toggle "Copy first request" do [set-face face false copy-workbench-text "Run my app and tell me what it does."]
        ]
    ]
]

lay-out-abilities: does [
    [
        group 3 [
            let-run: check "Run it" do [choose-for-llm-if-on]
            let-debug: check "Debug it" do [choose-for-llm-if-on]
            let-code: check "Run code" do [choose-for-llm-if-on]
            let-use: check "Use it" do [choose-for-llm-if-on]
            let-test: check "Test it" do [choose-for-llm-if-on]
            let-package: check "Package" do [choose-for-llm-if-on]
        ]
    ]
]

make-workbench-pages: does [
    workbench/pages: make map! reduce [
        'start first select face-of 'tab-body 'faces
        'ai make-panel 'group lay-out-build-with-ai none
        'code make-panel 'group lay-out-workbench-code none
        'package make-panel 'panel lay-out-package/with-details none
    ]
    workbench/parts: make map! reduce [
        'start-tabs first select face-of 'tab-strip 'faces
        'app-tabs make-panel 'group [
            start-tab: toggle "Start" on do [show-workbench-page 'start]
            ai-tab: toggle "Build with AI" do [show-workbench-page 'ai]
            code-tab: toggle "Code & debug" do [show-workbench-page 'code]
            package-tab: toggle "Package" do [show-workbench-page 'package]
        ] none
        'new-form first select face-of 'new-app-content 'faces
        'created make-panel 'group lay-out-created none
        'ai-inactive first select face-of 'ai-setup 'faces
        'ai-active make-panel 'group lay-out-ai-setup none
        'permissions-folded first select face-of 'permission-content 'faces
        'permissions-expanded make-panel 'group lay-out-abilities none
        'no-ai-changes first select face-of 'ai-changes 'faces
        'ai-changes make-panel 'group [
            view-changes: toggle "View changes" do [set-face face false show-changes]
        ] none
        'no-code-changes first select face-of 'code-changes 'faces
        'code-changes make-panel 'group [
            toggle "Changes" options [size: 132x40 max-size: 132x40] do [set-face face false show-changes]
        ] none
        'code-files first select face-of 'code-content 'faces
        'changes make-panel 'group lay-out-changes none
        'no-pause-tools first select face-of 'pause-tools 'faces
        'paused-tools make-panel 'group lay-out-paused-tools none
    ]
    if workbench/browser? [
        set-facet face-of 'hand-off-source 'text-body "Copy file path"
        set-facet face-of 'hand-off-change 'text-body "Copy file path"
    ]
    update-start-apps
    show-list 'llm-work ["AI activity will appear here."]
    show-ai-permissions false copy ability-words
]

mount-workbench-panel: func [slot [word!] pane [object!] /local holder] [
    holder: face-of slot
    unless same? pane first holder/faces [switch-panel holder pane none]
]

show-workbench-page: func [page [word!] /local tab] [
    if all [page <> 'start not workbench/folder] [exit]
    workbench/page: page
    mount-workbench-panel 'tab-body workbench/pages/:page
    either workbench/folder [
        foreach tab [start ai code package] [
            set-face face-of to word! join tab "-tab" tab = page
        ]
    ] [set-face face-of 'start-only-tab true]
    if page = 'package [check-package-page]
    keep-debugger-shortcuts
]

show-workbench-tabs: does [
    mount-workbench-panel 'tab-strip either workbench/folder [workbench/parts/app-tabs] [workbench/parts/start-tabs]
    show-workbench-page workbench/page
]

update-start-apps: func [/local rows] [
    rows: collect [
        foreach app workbench/recent [
            keep ajoin [app/2 "   " form app/1]
        ]
    ]
    show-list 'recent either empty? rows [["Apps you open will appear here."]] [rows]
]

create-from-start: func [/local folder title platforms] [
    if any [workbench/creating? workbench/opening?] [exit]
    folder: trim copy get-face face-of 'new-place
    if empty? folder [tell-status "Say which folder the new app goes in." exit]
    platforms: list-chosen-platforms new-platform-boxes
    if empty? platforms [tell-status "Tick at least one platform." exit]
    title: trim copy get-face face-of 'new-title
    workbench/creating?: true
    unless start-new dirize to-rebol-file folder title none platforms [workbench/creating?: false]
]

offer-created-app: does [
    set-face face-of 'created-title join get-face face-of 'folder " is ready"
    mount-workbench-panel 'new-app-content workbench/parts/created
    show-workbench-page 'start
]

copy-workbench-text: func [text [string!]] [
    either error? try [write clipboard:// text] [
        tell-status "The clipboard is unavailable."
    ] [tell-status "Copied."]
]

show-ai-setup: func [enabled? /local jar tool] [
    mount-workbench-panel 'ai-setup either enabled? [workbench/parts/ai-active] [workbench/parts/ai-inactive]
    unless enabled? [exit]
    jar: either workbench/tools [to-local-file workbench/tools] ["/path/to/jebol-devtools.jar"]
    tool: make map! reduce ['command "java" 'args reduce ["-jar" jar "mcp"]]
    set-face face-of 'mcp-configuration encode 'json make map! reduce ['mcpServers make map! reduce ['jebol tool]]
    set-face face-of 'ai-project join "1. On the service machine, open Claude Code in " form workbench/folder
]

show-ability-choices: func [open?] [
    mount-workbench-panel 'permission-content either open? [
        workbench/parts/permissions-expanded
    ] [workbench/parts/permissions-folded]
]

choose-run-place: func [/local row] [
    set-face face-of 'run-place false
    unless workbench/folder [exit]
    if workbench/dialog [exit]
    workbench/dialog: view/no-wait/options [
        group 1 [
            run-places: app-list do [show-run-place-option value]
            run-options: group 1 [group []]
            group [
                button "Choose where to run" do [keep-run-place]
                toggle "Cancel" do [close-dialog]
            ]
        ]
    ] [title: "Run in"]
    set-face/list in-dialog 'run-places reduce ['list place-names 'value none]
    row: index? find places workbench/place
    show-run-place-option row
]

show-run-place-option: func [row [integer! none!] /local holder label-value panel] [
    unless row [exit]
    workbench/place-choice: pick places row
    holder: in-dialog 'run-options
    label-value: case [
        find [page browser] workbench/place-choice ["Port"]
        find [android ios] workbench/place-choice ["Device"]
    ]
    panel: make-panel 'group either label-value [
        compose [group [label (label-value) place-value: field]]
    ] [[]] none
    switch-panel holder panel none
    if label-value [
        set-face select panel/names 'place-value either label-value = "Port" [workbench/run-port] [workbench/run-device]
    ]
]

keep-run-place: func [/local place panel field control] [
    place: workbench/place-choice
    panel: first select in-dialog 'run-options 'faces
    if field: select any [select panel 'names []] 'place-value [
        either find [page browser] place [
            workbench/run-port: trim copy get-face field
        ] [workbench/run-device: trim copy get-face field]
    ]
    workbench/place: place
    control: face-of 'run-place
    set-facet control 'text-body pick place-names index? find places place
    set-face control false
    close-dialog
]
