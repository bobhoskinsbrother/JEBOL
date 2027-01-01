Rebol [title: "Whether a newer version of the dev tools can be had"]

newer-versions: make object! [
    page: https://jebol.dev/start/download.html
    address: https://jebol.dev/assets/newest-version.txt
    most-read: 1024
    choices-file: own-folder/newer-versions.reb
    wanted?: true
    looked: none
    newest: none
    request: none
    own: 3.22.5.1

    load-choices: func [/local kept] [
        kept: make map! any [attempt [load/all choices-file] []]
        wanted?: false <> select kept 'wanted?
        looked: select kept 'looked
        newest: select kept 'newest
    ]

    keep-choices: does [
        make-dir/deep own-folder
        attempt [save choices-file reduce ['wanted? wanted? 'looked looked 'newest newest]]
    ]

    newer: does [
        all [wanted? newest newest > own newest]
    ]

    has-looked-today: does [
        true? all [looked 24:00 > abs difference now/precise looked]
    ]

    look: func [/local asking] [
        if any [not wanted? request has-looked-today] [exit]
        asking: make port! address
        asking/spec/headers: copy [User-Agent: "JEBOL Devtools"]
        asking/spec/max-content: most-read
        asking/awake: func [event] [hear event]
        unless error? try [open asking] [request: asking]
    ]

    hear: func [event] [
        switch event/type [
            connect [read event/port]
            error [
                event/port/state/error: none
                request: none
            ]
            close [request: none]
        ]
        true
    ]

    read-on: func [/local reply] [
        unless request [exit]
        reply: request/state
        case [
            not reply [request: none]
            reply/state = 'reading-data [
                if error? try [read reply/connection] [forget-request]
            ]
            all [reply/state = 'ready reply/info/status-code] [finish reply/info/status-code]
        ]
    ]

    finish: func [status [integer!] /local text] [
        text: attempt [to string! copy request]
        forget-request
        if all [status = 200 text] [learn text]
    ]

    forget-request: func [/local asked] [
        asked: request
        request: none
        if asked [attempt [close asked]]
    ]

    learn: func [text [string!] /local version] [
        if version: read-version text [
            newest: version
            looked: now/precise
            keep-choices
            show-newer-version
        ]
    ]

    read-version: func [text [string!] /local part] [
        part: [some digits]
        all [
            parse trim/all text [part 3 [#"." part]]
            attempt [to tuple! text]
        ]
    ]

    switch-to: func [on? [logic!]] [
        wanted?: on?
        unless wanted? [forget-request]
        keep-choices
        look
    ]
]

show-newer-version: func [/local newer] [
    newer: newer-versions/newer
    if newer [
        set-face face-of 'newer-version ajoin [
            "JEBOL Devtools " newer " is out. You have " newer-versions/own "."
        ]
    ]
    show-only 'versions case [
        not is-installed-app [[]]
        newer [[newer-version get-newer tell-of-newer]]
        true [[tell-of-newer]]
    ]
]

watch-for-newer-versions: does [
    newer-versions/load-choices
    set-face face-of 'tell-of-newer newer-versions/wanted?
    show-newer-version
    if is-installed-app [newer-versions/look]
]
