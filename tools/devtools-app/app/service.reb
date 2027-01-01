Rebol [title: "The dev tools' service"]

do %messages.reb
do %tools.reb
do %debug.reb
debug-template: debugger
do %files.reb
do %commands.reb
do %status.reb
do %values.reb
do %questions.reb
do %confined.reb
do %windows.reb
do %steps.reb
do %changes.reb
do %access.reb
do %socket.reb

service: make object! [
    clients: copy []
    stopped?: false
    idle-since: none
    release: form system/version

    connect: func [
        name [string!]
        permissions [word! block!]
        send [any-function!]
        /llm
        /local client
    ] [
        if stopped? [cause-error 'user 'message "The service has stopped"]
        unless any [
            permissions = 'all
            all [block? permissions parse permissions messages/abilities]
        ] [cause-error 'user 'message "Unknown client permissions"]
        client: make object! [
            name: none permissions: none current-app: none send: none
            positions: make map! []
            requests: make map! []
            llm?: false
        ]
        client/name: copy name
        client/llm?: true? llm
        client/permissions: either block? permissions [copy permissions] [permissions]
        client/send: :send
        append clients client
        idle-since: none
        client/send reduce ['service-version 'release release 'messages messages/version]
        client/send reduce ['permissions either block? permissions [copy permissions] [permissions]]
        client/send app-files/recent-apps
        client/send copy [current-app none]
        client
    ]

    disconnect: func [client [object!] /local connected] [
        unless connected: find/same clients client [exit]
        remove connected
        confined/stop client
        leave-current client
        foreach waiter copy statuses/pending [if same? waiter/client client [statuses/forget waiter]]
    ]

    can-request?: func [client [object!] ability [word!] name] [
        any [
            client/permissions = 'all
            all [client/llm? name = 'open-app]
            all [client/llm? name = 'leave-app]
            all [
                ability <> 'owner find client/permissions ability
                any [
                    name = 'open-app
                    not client/current-app
                    llm-access/permits client/current-app/folder ability client/llm?
                ]
            ]
        ]
    ]

    check-idle: func [instant [date!]] [
        if stopped? [exit]
        if not empty? clients [idle-since: none exit]
        foreach job commands/active [if job/kind = 'run [idle-since: none exit]]
        unless idle-since [idle-since: instant]
        if instant >= (idle-since + 1:00:00) [stop-service none none]
    ]

    stop-service: func [client [object! none!] number [integer! none!] /local connected] [
        stopped?: true
        commands/stop-all
        llm-access/stop
        if client [client/send reduce [number 'succeeded]]
        foreach connected copy clients [
            confined/stop connected
            questions/end-session connected
            connected/send copy/deep [service-stopped reason "stop-service was requested"]
        ]
        clear clients
    ]

    notify-clients: func [app message] [
        if all [app message/1 <> 'llm-permissions] [llm-access/refresh app]
        foreach client copy clients [
            if any [none? app same? app client/current-app] [client/send copy/deep message]
        ]
    ]

    leave-current: func [client /local previous] [
        unless previous: client/current-app [exit]
        questions/end-session client
        client/current-app: none
        if client/llm? [notify-clients previous reduce ['llm-disconnected 'name client/name]]
    ]

    open-app: func [client path /local app result joining?] [
        app: either client/permissions = 'all [
            app-files/open-folder path
        ] [app-files/open-folder/restricted path client/llm?]
        if string? app [return app]
        result: app-files/update-history app/folder true
        if string? result [return result]
        llm-access/refresh app
        if all [app/session not in-use? app] [watch-app app]
        joining?: not same? client/current-app app
        if joining? [
            leave-current client
            if client/llm? [notify-clients app reduce ['llm-connected 'name client/name]]
            client/current-app: app
        ]
        if client/llm? [llm-access/show-choice client app/access]
        notify-clients none app-files/recent-apps
        client/send copy/deep app-files/current-app app
        client/send copy/deep app-files/scripts app
        unless app/session [app/session: sessions/begin app]
        client/send copy/deep sessions/event app/session
        client/send app/debug/list-breakpoints
        client/send copy/deep llm-access/event app
        commands/send-state client app
        if joining? [
            foreach viewer clients [
                if all [viewer/llm? not same? viewer client same? viewer/current-app app] [
                    client/send reduce ['llm-connected 'name copy viewer/name]
                ]
            ]
        ]
        true
    ]

    shortest-rest: 0:00:00.5
    rest-per-look: 25

    clock: does [now/precise]

    rest-after: func [began [date!] ended [date!]] [
        ended + max shortest-rest rest-per-look * difference ended began
    ]

    in-use?: func [app] [
        foreach client clients [if same? app client/current-app [return true]]
        foreach job commands/active [if same? app job/app [return true]]
        false
    ]

    look-at-files: func ["Looks at the files that are due, and rests in proportion to what it took" instant [date!] /local began] [
        foreach app app-files/opened [
            if all [in-use? app any [none? app/scripts-due instant >= app/scripts-due]] [
                began: clock
                either any [none? app/others-due instant >= app/others-due] [
                    watch-app app
                    app/others-due: rest-after began clock
                    app/scripts-due: clock + shortest-rest
                ] [
                    watch-app/scripts app
                    app/scripts-due: rest-after began clock
                ]
            ]
        ]
    ]

    watch-files: does [foreach app app-files/opened [watch-app app]]

    watch-app: func [app /scripts /local before after changed listed declared others] [
        llm-access/refresh app
        before: app/files
        others: either scripts [app/other-files] [copy []]
        after: either scripts [app-files/scan app/folder] [app-files/scan/record app/folder others]
        if strict-equal? before after [
            unless strict-equal? app/other-files others [
                app/other-files: others
                sessions/report app
            ]
            exit
        ]
        app/other-files: others
        listed: app-files/scripts app
        app/files: after
        app/saved: now/precise
        changed: collect [
            foreach [file details] after [
                unless equal? details select/case/skip before file 2 [keep file]
            ]
            foreach [file details] before [unless find/case/skip after file 2 [keep file]]
        ]
        if find changed %app.reb [
            if declared: app-files/declaration app/folder [
                app-files/read-declaration app declared
                notify-clients app app-files/current-app app
            ]
            notify-clients none app-files/recent-apps
        ]
        unless strict-equal? listed app-files/scripts app [
            notify-clients app app-files/scripts app
        ]
        foreach file changed [notify-clients app reduce ['file-saved file]]
        sessions/report app
    ]

    find-debug-port: func [path [file!] /local app] [
        unless app: app-files/opened-at attempt [dirize to-real-file path] [
            return "Open this app in the dev tools' service first."
        ]
        unless app/debug/listen-port [return "Run this app before attaching a debugger."]
        reduce [app/debug/listen-port]
    ]

    perform-request: func [client request /local result] [
        switch/default request/2 [
            list-dir [
                result: app-files/list-directory request/3
                either string? result [result] [reduce [result]]
            ]
            open-app [open-app client request/3]
            leave-app [
                leave-current client
                if client/llm? [llm-access/show-choice client none]
                client/send copy [current-app none]
                true
            ]
            forget-app [
                result: app-files/update-history dirize clean-path request/3 false
                if true? result [notify-clients none app-files/recent-apps]
                result
            ]
            read-file [app-files/read-file client/current-app request/3]
            set-java [app-files/set-java request/3]
            set-editor [app-files/set-editor request/3]
            open-in-editor [app-files/open-in-editor client/current-app request/3 request/4]
            get-app-status [statuses/request client request]
            get-debug-port [find-debug-port request/3]
            register-run [commands/register-run request]
            get-registered-run [commands/registered-run request/3]
            allow-llm block-llm [llm-access/choose client request]
            get-changes start-session [sessions/request client/current-app request]
            list-windows [app-windows/request client request]
            run-script [confined/request client request]
            perform-steps repeat-steps [app-steps/request client request]
            list-variables inspect-value set-variable evaluate-code describe-word check-dialect [
                unless client/current-app [return "Open an app first."]
                paused-values/request client request
            ]
            pause resume step-over step-into step-out run-to-line [
                unless client/current-app [return "Open an app first."]
                client/current-app/debug/move client request
            ]
            list-calls [
                unless client/current-app [return "Open an app first."]
                client/current-app/debug/list-calls client request/1
            ]
            set-breakpoint clear-breakpoints pause-on-errors [
                unless client/current-app [return "Open an app first."]
                client/current-app/debug/configure client request
            ]
            describe-dialect create-app run-app restart-app stop-app check-package package-app package-release stop-packaging run-tests stop-tests [
                commands/submit client request
            ]
        ] [ajoin [request/2 " is not available yet"]]
    ]

    answer: func [client number result /local asked] [
        unless find/same clients client [exit]
        if asked: select client/requests number [
            remove/key client/requests number
            unless llm-access/permits asked/1 asked/2 client/llm? [
                result: ajoin [asked/3 " requires " asked/2 " permission"]
            ]
        ]
        either string? result [
            client/send reduce [number 'failed 'reason result]
        ] [
            client/send append reduce [number 'succeeded] either block? result [result] [[]]
        ]
    ]

    take-message: func [
        client [object!]
        text [string! binary!]
        /local request number name ability reason description
    ] [
        if any [stopped? not find/same clients client] [exit]
        request: messages/read-message text
        unless all [request integer? first request] [
            client/send copy/deep [message-rejected reason "a request must be one block beginning with its number"]
            exit
        ]
        number: first request
        name: second request
        ability: messages/check-request request
        reason: case [
            string? ability [ability]
            not can-request? client ability name [ajoin [name " requires " ability " permission"]]
            name = 'stop-service [stop-service client number exit]
            true [
                if all [client/permissions <> 'all client/current-app not find [open-app leave-app] name] [
                    put client/requests number reduce [client/current-app/folder ability name]
                ]
                perform-request client request
            ]
        ]
        if all [client/llm? client/current-app not string? reason] [
            description: switch name [
                run-app ["works on this app"]
                evaluate-code [join "runs code: " request/3]
            ]
            if description [
                notify-clients client/current-app reduce ['action-performed 'by client/name 'description description]
            ]
        ]
        unless reason = 'pending [answer client number reason]
    ]
]
