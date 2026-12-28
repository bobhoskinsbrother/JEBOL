Rebol [title: "Run a script with only the services granted"]

confined: make object! [
    active: copy []

    request: func [client message /local app source name folder file timeout job program asked] [
        unless app: client/current-app [return "Open an app first."]
        source: message/3
        folder: app/folder
        name: "code"
        if file? source [
            unless file: app-files/resolve-file folder source [return "Choose a script inside the app."]
            unless source: attempt [read/string file] [return "Cannot read this script."]
            set [folder name] split-path file
        ]
        if file: select message 'folder [
            folder: app-files/resolve-file app/folder file
            unless all [folder dir?/check folder] [return "Choose a folder inside the app."]
        ]
        timeout: any [select message 'timeout 10]
        if timeout < 0 [return "A timeout cannot be negative."]
        asked: make map! reduce [
            'source source 'name form name 'folder to-local-file folder 'seconds timeout
            'given collect [foreach grant any [select message 'grant []] [keep form grant]]
        ]
        job: make jar-command [owner: none number: none deadline: none]
        program: scratch-runtime/prepare job
        if string? program [return program]
        job/owner: client
        job/number: message/1
        job/deadline: now/precise + 0:00:20 + to time! timeout
        write job/file-named %input.json encode 'json asked
        job/process: call/input/output/error append program "--confined"
            job/file-named %input.json job/file-named %answer.json job/file-named %errors.txt
        append active job
        'pending
    ]

    describe: func [answer /local result] [
        if answer/failed [return answer/failed]
        result: switch/default answer/ended [
            "PRODUCED_VALUE" [answer/value]
            "RAISED" [join "failed " answer/value]
            "QUIT_EARLY" ["quit"]
            "HALTED" ["halted"]
        ] ["stopped"]
        reduce [
            'outcome result 'output answer/printed 'service-requests collect [
                foreach name answer/used [keep join "used " name]
                foreach name answer/refused [keep join "refused " name]
            ]
        ]
    ]

    finish: func [job answer] [
        remove find/same active job
        attempt [delete-dir job/folder]
        service/answer job/owner job/number answer
    ]

    stop: func [client] [
        foreach job copy active [
            if same? client job/owner [job/stop finish job "The client disconnected."]
        ]
    ]

    poll: func [instant /local answer] [
        foreach job copy active [
            case [
                map? answer: attempt [decode 'json read/string job/file-named %answer.json] [
                    finish job describe answer
                ]
                instant >= job/deadline [
                    job/stop
                    finish job "The script's process did not answer."
                ]
            ]
        ]
    ]
]
