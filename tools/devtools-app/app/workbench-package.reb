Rebol [title: "The workbench's Package page"]

package-boxes: [for-linux for-mac for-windows for-web for-android for-ios]

lay-out-package: does [
    copy/deep [
        panel 1 [
            text "Platforms"
            group 3 [
                for-linux: check "Linux"
                for-mac: check "Mac"
                for-windows: check "Windows"
                for-web: check "Web"
                for-android: check "Android"
                for-ios: check "iOS"
            ]
            text "Options"
            group [
                as-service: check "Service"
                as-release: check "Release"
            ]
            text "What app.reb still needs"
            package-checks: check-list
            package: button "Make packages" do [start-package]
        ]
        panel 1 [
            title "Files made"
            package-files: work-list
        ]
    ]
]

reset-package-page: func [platforms [block!] /local at] [
    workbench/package-check-request: none
    repeat at length? package-boxes [
        set-face face-of package-boxes/:at not none? find platforms pick [linux mac windows web android ios] at
    ]
    foreach name [as-service as-release] [set-face face-of name false]
    show-package-check "Open Package to check app.reb."
    clear-package-files
]

check-package-page: does [
    workbench/package-check-request: workbench/request-number + 1
    show-package-check "Checking app.reb..."
    send-request [check-package]
]

show-package-check: func [text [string!]] [
    show-list 'package-checks split strip-escapes copy text newline
]

start-package: func [/local request] [
    request: reduce [
        either is-chosen 'as-release ['package-release] ['package-app]
        'platforms platform-words list-chosen-platforms package-boxes
    ]
    if is-chosen 'as-service [append request 'as-service]
    tell-notice ""
    send-request request
]

clear-package-files: does [
    clear workbench/package-files
    show-package-files
]

record-package-file: func [platform [word!] path [file!] /local made] [
    made: reduce [platform path]
    unless find/only workbench/package-files made [
        append/only workbench/package-files made
        show-package-files
    ]
]

show-package-files: does [
    show-list 'package-files either empty? workbench/package-files [
        ["Package files will appear here."]
    ] [
        collect [
            foreach made workbench/package-files [keep ajoin [made/1 "   " made/2]]
        ]
    ]
]
