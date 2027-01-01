Rebol [title: "The workbench's Start page"]

new-platform-boxes: [new-linux new-mac new-windows new-web new-android new-ios]

lay-out-start: does [
    copy/deep [
        panel 1 [
            title "Your apps"
            recent: app-list do [open-recent value]
            open-folder: outline-button "Open another folder..." do [browse-service-folders]
            versions: group 1 [
                newer-version: text ""
                get-newer: outline-button "Get it" do [browse newer-versions/page]
                tell-of-newer: check "Say when there is a newer version" on do [
                    newer-versions/switch-to is-chosen 'tell-of-newer
                    show-newer-version
                ]
            ]
        ]
        new-app-card: group 1 [
            new-form: panel 1 [
                title "New app"
                group 2 [
                    text "Name" options [size: 56x40]
                    new-title: short-field
                    text "Folder" options [size: 56x40]
                    group 2 [
                        new-place: short-field
                        choose-place: outline-button "Change" do [browse-service-folders/for-new]
                    ]
                ]
                text "Platforms"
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
            created: panel 1 [
                created-title: title "Your app is ready"
                text "Tell an LLM what it should do, or open its source and write it."
                group [
                    build-it: button "Build it with AI" do [show-workbench-page 'ai]
                    write-it: outline-button "Write it yourself" do [show-workbench-page 'code]
                ]
                new-another: outline-button "Create another app" do [show-only 'new-app-card [new-form]]
            ]
        ]
    ]
]

show-recent-apps: func [/local rows] [
    rows: collect [
        foreach app workbench/recent [keep ajoin [app/2 "   " form app/1]]
    ]
    show-list 'recent either empty? rows [["Apps you open will appear here."]] [rows]
]

open-recent: func [number [integer! none!] /local app] [
    if all [number app: pick workbench/recent number] [open-app app/1]
]

list-chosen-platforms: func [names [block!] /local at] [
    collect [
        repeat at length? names [
            if is-chosen names/:at [keep platform-switches/:at]
        ]
    ]
]

platform-words: func [switches] [
    collect [foreach flag switches [keep to word! skip flag 2]]
]

create-from-start: func [/local folder title platforms request] [
    if any [workbench/creating? workbench/opening?] [exit]
    folder: trim copy get-face face-of 'new-place
    if empty? folder [tell-notice "Say which folder the new app goes in." exit]
    platforms: list-chosen-platforms new-platform-boxes
    if empty? platforms [tell-notice "Tick at least one platform." exit]
    title: trim copy get-face face-of 'new-title
    request: reduce ['create-app dirize to-rebol-file folder 'platforms platform-words platforms]
    append request reduce ['title title]
    workbench/creating?: true
    tell-notice "Making the app..."
    unless send-request request [workbench/creating?: false]
]

offer-created-app: does [
    set-face face-of 'created-title join workbench/title " is ready"
    show-only 'new-app-card [created]
    show-workbench-page 'start
]
