Rebol [title: "The browser workbench's service addresses"]

browser-connections: make object! [
    file: join system/options/data %devtools-connections.reb
    window: none
    active-address: copy ""
    host-address: copy ""
    addresses: copy []
    keys: make map! []
    path-char: complement charset "?#^M^/^- "
    authority-char: complement charset "/@?#^M^/^- "
    hex: charset "0123456789abcdefABCDEF"

    use-page-origin: func [origin [string! none!] /local address] [
        address: all [
            origin
            case [
                find/match origin "https://" [join "wss://" skip origin 8]
                find/match origin "http://" [join "ws://" skip origin 7]
            ]
        ]
        host-address: either address [join address "/jebol-service/"] [copy ""]
    ]

    is-address?: func [text /local authority] [
        all [
            parse text [["ws://" | "wss://"] copy authority to "/" "/" any path-char]
            parse authority [some authority-char]
        ]
    ]

    load-history: func [/local saved address] [
        clear addresses
        saved: attempt [transcode read file]
        if all [saved single? saved block? saved/1] [
            foreach address saved/1 [
                if all [string? address is-address? address #"/" = last address not find/case addresses address] [
                    append addresses address
                ]
            ]
        ]
    ]

    with-key: func [text /local slash base key] [
        unless is-address? text [return "Enter a ws:// or wss:// service URL."]
        if strict-equal? text host-address [return reduce [text none to url! text]]
        slash: find/last text #"/"
        base: copy/part text next slash
        key: either tail? next slash [select/case keys base] [copy next slash]
        unless all [key parse key [64 hex]] [return "Enter the owner key at the end of the service URL."]
        reduce [base key to url! join base key]
    ]

    remember: func [address key /local previous] [
        if previous: find/case addresses address [remove previous]
        insert addresses address
        if key [put/case keys address key]
        true? attempt [
            make-dir/deep system/options/data
            write file mold addresses
            true
        ]
    ]
]
