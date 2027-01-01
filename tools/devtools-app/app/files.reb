Rebol [title: "The apps and files of the dev tools' service"]

app-files: make object! [
    left-out: [%build/ %.git/ %.gradle/ %node_modules/]
    most-remembered: 8
    opened: copy []

    opened-at: func [folder [file! none!] /local app] [
        foreach app opened [if strict-equal? folder app/folder [return app]]
        none
    ]

    resolve-file: func [folder path] [
        all [
            not empty? path
            not find/match path %/
            not find path #"\"
            not find path #":"
            not find split to string! path "/" ".."
            real-file-within folder path
        ]
    ]

    real-file-within: func [folder path /local real] [
        all [
            real: attempt [to-real-file folder/:path]
            find/match/case real folder
            real
        ]
    ]

    declaration: func [folder /local file] [
        all [
            file: resolve-file folder %app.reb
            not dir?/check file
            any [attempt [transcode read file] copy []]
        ]
    ]

    app-title: func [folder declared /local title] [
        title: select declared to set-word! 'title
        either string? title [title] [form second split-path folder]
    ]

    list-directory: func [folder /local names path declared item] [
        unless names: attempt [sort read dirize folder] [return "Cannot list this folder."]
        collect [
            foreach name names [
                item: reduce [name]
                if all [
                    dir? name
                    path: attempt [dirize to-real-file folder/:name]
                    declared: declaration path
                ] [append item reduce ['app app-title path declared]]
                keep/only item
            ]
        ]
    ]

    recent-apps: func [/local rows declared] [
        rows: collect [
            foreach folder settings/folders [
                if declared: declaration folder [keep/only reduce [folder app-title folder declared]]
            ]
        ]
        reduce ['recent-apps rows]
    ]

    update-history: func [folder remember? /local folders before] [
        before: settings/folders
        folders: copy before
        remove-each old folders [any [strict-equal? folder old not declaration old]]
        if remember? [insert folders folder]
        clear skip folders most-remembered
        settings/folders: folders
        if error? try [keep-settings] [
            settings/folders: before
            return "Cannot save the recent apps."
        ]
        true
    ]

    scan: func [folder /record entries /local walk files] [
        files: copy []
        walk: func [under /local path real details script?] [
            foreach name sort any [attempt [read folder/:under] copy []] [
                path: join under name
                either dir? name [
                    if all [
                        not find left-out name
                        real: resolve-file folder path
                        strict-equal? dirize real folder/:path
                    ] [walk path]
                ] [
                    script?: find [%.reb %.r3 %.r] suffix? name
                    if all [
                        any [script? record]
                        real: either script? [resolve-file folder path] [real-file-within folder path]
                        details: attempt [query real [date size]]
                    ] [append either script? [files] [entries] reduce [path details]]
                ]
            ]
        ]
        walk %""
        files
    ]

    open-folder: func [path /restricted explicit? /local folder declared app] [
        folder: attempt [dirize to-real-file path]
        if all [restricted folder not llm-access/permits folder 'run explicit?] [
            return "open-app requires run permission"
        ]
        unless all [folder declared: declaration folder] [
            return ajoin ["There is no app.reb in " to-local-file path ", so it is not an app's folder."]
        ]
        foreach existing opened [
            if strict-equal? existing/folder folder [
                read-declaration existing declared
                return existing
            ]
        ]
        app: make object! [
            folder: none title: none entry: none platforms: none files: none
            run-options: none
            state: copy [idle]
            output: copy ""
            debug: none
            session: none
            access: none
            other-files: copy []
            saved: none
            scripts-due: none
            others-due: none
            problems: copy []
            problems-run: none
            waits?: false
        ]
        app/folder: folder
        read-declaration app declared
        app/files: scan/record folder app/other-files
        app/debug: make debug-template []
        app/debug/attach-app app
        append opened app
        app
    ]

    read-declaration: func [app declared /local entry targets] [
        app/title: app-title app/folder declared
        entry: select declared to set-word! 'entry
        app/entry: either file? entry [entry] [%main.reb]
        targets: select declared to set-word! 'platforms
        app/platforms: either all [block? targets parse targets messages/platforms] [targets] [copy []]
    ]

    current-app: func [app] [
        reduce ['current-app app/folder 'title app/title 'entry app/entry 'platforms app/platforms]
    ]

    scripts: func [app] [
        reduce ['script-files collect [foreach [file details] app/files [keep file]]]
    ]

    read-file: func [app path /local real] [
        unless app [return "Open an app first."]
        unless real: resolve-file app/folder path [return "Choose a file inside the app."]
        any [attempt [reduce ['text read/string real]] "Cannot read this file."]
    ]

    editor-words: func [command /local words space plain part] [
        unless string? command [return none]
        words: copy []
        space: charset " ^-"
        plain: complement charset { ^-^/^M"}
        unless parse command [
            any space some [
                [#"^"" copy part to #"^"" skip | copy part some plain]
                (append/only words part)
                [some space | end]
            ]
        ] [return none]
        unless empty? first words [return words]
        none
    ]

    set-editor: func [command /local before] [
        unless editor-words command [return "Choose an editor command."]
        before: settings/editor
        settings/editor: command
        if error? try [keep-settings] [
            settings/editor: before
            return "Cannot save the editor command."
        ]
        true
    ]

    open-in-editor: func [app file line /local words path argument] [
        unless app [return "Open an app first."]
        unless words: editor-words settings/editor [return "Choose an editor first."]
        unless all [path: resolve-file app/folder file not dir?/check path] [
            return "Choose a file inside the app."
        ]
        if all [line line < 1] [return "A line number must be positive."]
        argument: to-local-file path
        if line [append argument join ":" line]
        if error? try [call append words argument] [return "Cannot start the editor."]
        true
    ]

    set-java: func [folder /local home version before] [
        folder: dirize clean-path folder
        foreach home reduce [folder join folder %Contents/Home/] [
            if all [version: read-java-version home version >= oldest-java] [
                before: settings/java
                settings/java: home
                if error? try [keep-settings] [
                    settings/java: before
                    return "Cannot save the JDK folder."
                ]
                return true
            ]
        ]
        ajoin [to-local-file folder " is not a JDK of " oldest-java " or later."]
    ]
]
