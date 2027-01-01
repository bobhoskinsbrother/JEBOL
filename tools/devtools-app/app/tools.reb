Rebol [title: "The dev tools' commands, and what they need"]

oldest-java: 25
digits: charset "0123456789"
on-windows: system/platform = 'Windows

platform-switches: ["--linux" "--mac" "--windows" "--web" "--android" "--ios"]

own-folder: dirize system/options/data
settings-file: own-folder/devtools-settings.reb
settings: make map! any [
    attempt [load/all settings-file]
    []
]
settings/java: any [settings/java _]
settings/tools: any [settings/tools _]
settings/folders: any [settings/folders copy []]
settings/breakpoints: any [settings/breakpoints copy []]

keep-settings: does [
    make-dir/deep own-folder
    save settings-file to block! settings
]

name-program: func [name [string!]] [
    to file! either on-windows [join name ".exe"] [name]
]

read-java-version: func [
    "Returns the version of the JDK in a folder, or none where it holds no whole JDK."
    home [file!]
    /local release version
] [
    all [
        exists? home/bin/(name-program "jpackage")
        release: attempt [read/string home/release]
        parse release [thru {JAVA_VERSION="} copy version some digits to end]
        to integer! version
    ]
]

list-folders: func [parent [file!] /local names] [
    names: any [attempt [read parent] copy []]
    collect [foreach name names [if dir? name [keep parent/:name]]]
]

is-installed-app: does [
    %jebol-app/ = second split-path what-dir
]

list-java-homes: func [/local home] [
    collect [
        if settings/java [keep settings/java]
        if is-installed-app [
            foreach place [%../../runtime/ %../../runtime/Contents/Home/] [keep clean-path place]
        ]
        if home: get-env "JAVA_HOME" [keep dirize to-rebol-file home]
        switch system/platform [
            Linux [keep list-folders %/usr/lib/jvm/]
            macOS [
                foreach each list-folders %/Library/Java/JavaVirtualMachines/ [keep join each %Contents/Home/]
            ]
            Windows [
                foreach maker ["Java" "Eclipse Adoptium" "Microsoft" "Zulu" "Amazon Corretto"] [
                    keep list-folders dirize join %/C/Program%20Files/ maker
                ]
            ]
        ]
        keep list-folders dirize join to-rebol-file any [get-env "HOME" get-env "USERPROFILE" "."] %/.jdks/
    ]
]

find-java: func ["Returns the first JDK new enough to use, or none." /local version] [
    foreach home list-java-homes [
        version: read-java-version home
        if all [version version >= oldest-java] [return home]
    ]
    none
]

find-tools: func [
    "Returns the dev tools' jar: the one the app was started with, the one it carries, or the one chosen before."
    given [file! none!]
    /local carried
] [
    carried: %tools/jebol-devtools.jar
    foreach each reduce [given carried settings/tools] [
        if all [each exists? each] [return clean-path each]
    ]
    none
]

add-value: func [words [block!] switch-name [string!] value [string! none!]] [
    if all [value not empty? value: trim copy value] [append words reduce [switch-name value]]
]

make-new-words: func [asked [map!] /local words] [
    words: reduce ["new" to-local-file asked/folder]
    add-value words "--title" asked/title
    add-value words "--id" asked/id
    append words asked/platforms
]

make-run-words: func [asked [map!] /local words] [
    words: copy ["run"]
    switch any [asked/place 'window] [
        window [append words "--screen=window"]
        page [append words "--screen=web"]
        browser [append words "--web"]
        android [append words "--android"]
        ios [append words "--ios"]
    ]
    add-value words "--device" asked/device
    add-value words either asked/place = 'page ["--page-port"] ["--port"] asked/port
    if asked/debugged [append words reduce ["--debug-port" "0"]]
    append words to-local-file asked/folder
]

make-package-words: func [asked [map!] /local words] [
    words: copy ["package"]
    append words asked/platforms
    if asked/service [append words "--service"]
    if asked/release [append words "--release"]
    append words to-local-file asked/folder
]

make-test-words: func [asked [map!] /local words] [
    words: reduce ["test" "--results" to-local-file asked/results]
    if asked/file [append words reduce ["--file" to-local-file asked/file]]
    add-value words "--name" asked/name
    if asked/timeout [append words reduce ["--within" form asked/timeout]]
    switch asked/place [
        page browser [append words "--web"]
        android [append words "--android"]
        ios [append words "--ios"]
    ]
    add-value words "--device" asked/device
    append words to-local-file asked/folder
]

make-ai-words: func [asked [map!] /local words listed] [
    words: copy ["ai"]
    either asked/is-on [
        listed: copy ""
        foreach ability asked/abilities [append listed join "," ability]
        append words reduce ["--on" join "--only=" next listed]
    ] [
        append words "--off"
    ]
    append words to-local-file asked/folder
]

end-process: func ["Ends a process and those it started." process [integer!]] [
    either on-windows [
        call/wait/output reduce ["taskkill" "/PID" form process "/T" "/F"] none
    ] [
        try [access-os/set 'pid process]
    ]
]

quote-word: func [word [string!]] [
    either find word #" " [rejoin [{"} word {"}]] [word]
]

write-command-line: func ["What would be typed in a terminal." words [block!] /local line] [
    line: copy "java -jar jebol-devtools.jar"
    foreach word words [append append line #" " quote-word word]
    line
]

jar-command: make object! [
    name: %devtools-command
    process: none
    folder: none
    ended: none
    given: none

    file-named: func [name [file!]] [folder/:name]

    is-running: does [not none? process]

    start: func [java [file!] tools [file!] words [block!] /local program] [
        folder: dirize own-folder/:name
        make-dir/deep folder
        foreach each [%output.txt %errors.txt %status.txt] [
            if exists? file-named each [delete file-named each]
        ]
        given: make map! reduce [%output.txt 0 %errors.txt 0]
        ended: none
        program: reduce [
            to-local-file java/bin/(name-program "java")
            join "-Djebol.status=" to-local-file file-named %status.txt
            "-Djebol.devtools.managed=true"
            "-jar" to-local-file tools
        ]
        process: call/output/error append program words file-named %output.txt file-named %errors.txt
    ]

    read-new: func [
        "Returns what was printed since the last time, in whole lines while the command runs."
        name [file!]
        /local from bytes end
    ] [
        unless exists? file-named name [return ""]
        from: given/:name
        if from >= size? file-named name [return ""]
        bytes: read/seek file-named name from
        unless ended [
            end: find/last/tail bytes #{0A}
            bytes: either end [copy/part bytes end] [#{}]
        ]
        given/:name: from + length? bytes
        to string! replace/all bytes #{0D0A} #{0A}
    ]

    look: func [
        "Returns what is newly printed. ENDED is set once the command is over."
        /local status
    ] [
        if all [process exists? file-named %status.txt] [
            status: trim/all read/string file-named %status.txt
            unless empty? status [
                ended: to integer! status
                process: none
            ]
        ]
        either folder [join read-new %output.txt read-new %errors.txt] [copy ""]
    ]

    stop: does [
        if process [
            end-process process
            process: none
            ended: 'stopped
        ]
    ]
]

ai-command: make jar-command [name: %devtools-ai]
