Rebol [title: "Package checks and files in the service-backed workbench"]

reset-package-page: func [platforms [block!]] [
    workbench/package-check-request: none
    foreach [name platform] [
        for-linux linux for-mac mac for-windows windows for-web web for-android android for-ios ios
    ] [set-face face-of name not none? find platforms platform]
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
