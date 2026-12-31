Rebol [title: "Read-only changes since the app was first opened"]

sessions: make object! [
    sequence: 0
    exclusions: [
        "build/**" ".git/**" ".gradle/**" ".kotlin/**" "node_modules/**" ".jebol/**"
        ".mcp.json" ".env" ".env.*" "android-signing.properties" "ios-signing.properties"
        "apt-signing.properties"
        "*.jks" "*.keystore" "*.p12" "*.pem" "*.key" "*.p8"
    ]

    find-git: func [/local program] [
        foreach folder split any [get-env "PATH" ""] either on-windows [";"] [":"] [
            if empty? folder [continue]
            program: join dirize to-rebol-file folder name-program "git"
            unless exists? program [continue]
            if all [
                system/platform = 'macOS
                program = %/usr/bin/git
                not zero? call/wait/output/error ["/usr/bin/xcode-select" "-p"] none none
            ] [continue]
            return to-local-file program
        ]
        none
    ]

    git: func [session words /local command before result output errors] [
        command: reduce [session/program "-C" to-local-file session/folder]
        unless words/1 = "init" [
            append command reduce [
                join "--git-dir=" to-local-file session/repository
                join "--work-tree=" to-local-file session/folder
                "-c" "core.autocrlf=false" "-c" "core.filemode=false"
                "-c" join "core.hooksPath=" to-local-file session/repository/no-hooks
            ]
        ]
        before: copy []
        foreach key [
            "GIT_CONFIG_GLOBAL" "GIT_CONFIG_NOSYSTEM" "GIT_CONFIG_COUNT" "GIT_CONFIG_PARAMETERS"
            "GIT_DIR" "GIT_WORK_TREE" "GIT_INDEX_FILE" "GIT_OBJECT_DIRECTORY" "GIT_COMMON_DIR"
            "GIT_ALTERNATE_OBJECT_DIRECTORIES" "GIT_LITERAL_PATHSPECS" "GIT_ATTR_NOSYSTEM"
            "GIT_CONFIG" "GIT_EXTERNAL_DIFF" "XDG_CONFIG_HOME"
        ] [
            append before reduce [key get-env key]
            set-env key none
        ]
        set-env "GIT_CONFIG_GLOBAL" to-local-file session/repository/no-config
        set-env "GIT_CONFIG_NOSYSTEM" "1"
        set-env "GIT_ATTR_NOSYSTEM" "1"
        set-env "XDG_CONFIG_HOME" to-local-file session/repository
        output: copy #{}
        errors: copy ""
        result: try [call/wait/output/error append command words output errors]
        foreach [key value] before [set-env key value]
        unless all [integer? result zero? result] [
            cause-error 'user 'message any [all [not empty? errors errors] "Git could not compare these files."]
        ]
        to string! output
    ]

    snapshot: func [session /local words] [
        git session ["read-tree" "--empty"]
        words: copy ["add" "-A" "--" "."]
        foreach pattern exclusions [append words join ":(exclude,icase,glob)**/" pattern]
        git session words
    ]

    begin: func [app /local session problem] [
        session: make object! [
            folder: none repository: none program: none since: now/precise tree: none
            files: copy [] reason: none
        ]
        session/folder: app/folder
        if error? problem: try [
            session/program: find-git
            either session/program [
                until [
                    sequence: sequence + 1
                    session/repository: dirize join own-folder to file! ajoin ["changes/" sequence ".git"]
                    not exists? session/repository
                ]
                make-dir/deep session/repository
                git session reduce ["init" "--bare" "--template=" to-local-file session/repository]
                snapshot session
                session/tree: trim/all git session ["write-tree"]
            ] [session/reason: "Git is not installed."]
        ] [session/reason: form problem]
        session
    ]

    event: func [session] [
        either session/reason [
            reduce ['changed-files 'unavailable 'reason session/reason]
        ] [reduce ['changed-files 'since session/since session/files]]
    ]

    diff: func [session options /local words] [
        words: copy ["diff" "--cached" "--no-renames" "--no-ext-diff" "--no-textconv" "--no-color"]
        append words options
        append words session/tree
        words
    ]

    refresh: func [session /local names counts fields rows row kind path] [
        snapshot session
        names: split git session diff session ["--name-status" "-z"] #"^@"
        counts: split git session diff session ["--numstat" "-z"] #"^@"
        rows: copy []
        foreach [status name] names [
            if empty? status [break]
            kind: switch/default status ["A" ['created] "D" ['deleted]] ['modified]
            path: to file! name
            row: reduce [path kind]
            fields: split take counts tab
            unless fields/1 = "-" [
                append row reduce ['added to integer! fields/1 'removed to integer! fields/2]
            ]
            append/only rows row
        ]
        session/files: rows
    ]

    report: func [app /local session problem] [
        unless session: app/session [exit]
        if session/reason [exit]
        if error? problem: try [refresh session] [session/reason: form problem]
        service/notify-clients app event session
    ]

    hunks: func [session path context /local words chunks lines old new] [
        words: diff session reduce [join "--unified=" context]
        append words reduce ["--" join ":(literal)" form path]
        chunks: copy []
        foreach line split git session words newline [
            either parse line [
                "@@ -" copy old some digits opt ["," some digits]
                " +" copy new some digits opt ["," some digits] " @@" to end
            ] [
                lines: copy []
                append/only chunks reduce ['old-line to integer! old 'new-line to integer! new 'lines lines]
            ] [
                if all [lines not empty? line find " +-" first line] [
                    append lines reduce [
                        switch first line [#" " ['unchanged] #"+" ['added] #"-" ['removed]]
                        copy next line
                    ]
                ]
            ]
        ]
        chunks
    ]

    request: func [app message /local session path context problem result] [
        unless app [return "Open an app first."]
        if message/2 = 'start-session [
            session: begin app
            if session/reason [return session/reason]
            app/session: session
            service/notify-clients app event session
            return true
        ]
        session: app/session
        if session/reason [return session/reason]
        if file? message/3 [
            path: message/3
            if any [
                empty? path find/match path %/ find path #"\" find path #":"
                find split to string! path "/" ".."
            ] [return "Choose a file inside the app."]
        ]
        context: any [select message 'context 3]
        if context < 0 [return "Context cannot be negative."]
        if error? problem: try [
            refresh session
            result: collect [
                foreach row session/files [
                    if any [not path strict-equal? row/1 path] [
                        keep/only reduce [row/1 either row/3 [hunks session row/1 context] [copy []]]
                    ]
                ]
            ]
        ] [return form problem]
        reduce [result]
    ]
]
