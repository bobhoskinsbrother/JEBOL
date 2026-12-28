Rebol [title: "A private process for a client's questions"]

scratch-runtime: make object! [
    sequence: 0

    prepare: func [job /local java tools runtime] [
        unless java: any [commands/java find-java] [return "Choose a JDK first."]
        unless tools: any [commands/tools find-tools none] [return "Cannot find jebol-devtools.jar."]
        until [
            sequence: sequence + 1
            job/folder: dirize join own-folder to file! ajoin ["questions/" sequence]
            not exists? job/folder
        ]
        make-dir/deep job/folder
        unless zero? call/wait/output/error reduce [
            to-local-file java/bin/(name-program "jar")
            "--extract" "--file" to-local-file tools "--dir" to-local-file job/folder
            "dev/jebol/devtools/runtime/desktop/jebol-dev.jar" "dev/jebol/devtools/runtime/desktop/jebol-full.jar"
        ] none none [return "Cannot prepare the runtime for questions."]
        runtime: job/file-named %dev/jebol/devtools/runtime/desktop/jebol-dev.jar
        unless exists? runtime [return "The dev tools do not carry the runtime for questions."]
        reduce [to-local-file java/bin/(name-program "java") "-Xmx512m" "-jar" to-local-file runtime]
    ]
]

questions: make object! [
    start: func [client /local job program script] [
        job: make jar-command [
            debug: make debug-template []
            question: none
            deadline: none
            printed: copy ""
        ]
        program: scratch-runtime/prepare job
        if string? program [return program]
        script: job/file-named %asking.reb
        write script ajoin ["Rebol []^/change-dir " mold client/current-app/folder "^/none^/"]
        job/debug/breakpoints: reduce [script 3 true none none none]
        job/given: make map! reduce [%output.txt 0 %errors.txt 0]
        job/process: call/output/error append program reduce [
            "--debug-port" "0" "--with-editor" to-local-file script
        ] job/file-named %output.txt job/file-named %errors.txt
        job/deadline: now/precise + 0:01:00
        client/questions: job
    ]

    request: func [client message /local job] [
        job: any [client/questions start client]
        if string? job [return job]
        if any [job/question job/debug/evaluation] [return "The session is already evaluating code."]
        job/question: message
        'pending
    ]

    end-session: func [client /local job] [
        if job: client/questions [
            client/questions: none
            if job/question [service/answer client job/question/1 "The session ended before the code could run."]
            job/debug/lose
            job/stop
            attempt [delete-dir job/folder]
        ]
    ]

    poll: func [instant /local job adapter port question] [
        foreach client copy service/clients [
            unless job: client/questions [continue]
            adapter: job/debug
            unless all [client/current-app service/can-request? client 'code 'evaluate-code] [
                end-session client
                continue
            ]
            if all [question: adapter/evaluation instant >= question/deadline] [
                adapter/reply question/sequence "The code timed out. The session ended and its words were lost."
                end-session client
                continue
            ]
            unless question: job/question [continue]
            case [
                adapter/is-stopped [
                    job/question: none
                    paused-values/evaluate client question adapter false
                ]
                instant >= job/deadline [
                    service/answer client question/1 ajoin ["The session did not start. " job/printed]
                    job/question: none
                    end-session client
                ]
                not adapter/connection [
                    append job/printed job/look
                    if parse job/printed [thru "Debugging at 127.0.0.1:" copy port some digits "." to end] [
                        adapter/connect to integer! port
                    ]
                ]
            ]
        ]
    ]
]
