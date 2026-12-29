Rebol [title: "The app that is open somewhere else, and the LLM that works on it"]

open-note: %build/jebol/run/open.json
longest-moment: 0:00:00.3
most-work: 500

ability-boxes: [let-run let-debug let-code let-use let-test let-package]
ability-words: ["run" "debug" "code" "use" "test" "package"]

sharing: make object! [
    joined: none
    given-up: none
    held-since: none
    is-pause-wanted: false
    is-stop-shown: false
    work: copy []
    is-work-seen: false
    settings-seen: none
]

read-note: does [
    attempt [decode 'json read/string workbench/folder/:open-note]
]

name-note: func [note [map!]] [reduce [note/port note/process]]

look-for-open-app: func ["Connects to the app if something else has it open." /local note] [
    if any [
        not workbench/folder
        workbench/running?
        testing/running?
        debugger/connection
    ] [exit]
    unless note: read-note [exit]
    if sharing/given-up = name-note note [exit]
    sharing/joined: note
    debugger/connect note/port
]

let-go-of-open-app: does [
    if sharing/joined [
        sharing/given-up: name-note sharing/joined
        sharing/joined: none
        debugger/lose
        forget-stop
    ]
]

stop-open-app: func [/local process] [
    unless sharing/joined [exit]
    process: sharing/joined/process
    let-go-of-open-app
    end-process process
    tell-status "Stopped"
]

show-lasting-pause: does [
    if all [
        sharing/held-since
        debugger/is-stopped
        longest-moment < difference now/precise sharing/held-since
    ] [show-stop "pause" none]
]

add-work: func [text [string!] /local width] [
    foreach line split trim/tail copy text #"^/" [append sharing/work detab line]
    if most-work < length? sharing/work [
        remove/part sharing/work (length? sharing/work) - most-work
    ]
    width: columns-of 'llm-work
    show-list 'llm-work collect [foreach line sharing/work [keep wrap-line line width]]
    bring-into-view face-of 'llm-work length? sharing/work
]

list-abilities: has [at] [
    collect [
        repeat at length? ability-boxes [
            if is-chosen ability-boxes/:at [keep ability-words/:at]
        ]
    ]
]

choose-for-llm: func [/local request] [
    unless has-app [
        show-ai-settings
        exit
    ]
    request: either is-chosen 'let-llm [
        reduce ['allow-llm collect [foreach ability list-abilities [keep to word! ability]]]
    ] [copy [block-llm]]
    unless send-command request [
        either workbench/remote? [
            show-ai-permissions workbench/ai-enabled? workbench/ai-abilities
        ] [show-ai-settings]
    ]
]

show-ai-settings: func [/local file kept allowed] [
    if workbench/remote? [exit]
    file: workbench/folder
    kept: if file [
        file: file/:ai-settings
        if exists? file [any [attempt [decode 'json read/string file] make map! [on #(false) allowed []]]]
    ]
    allowed: either kept [any [kept/allowed []]] [ability-words]
    show-ai-permissions true? all [kept kept/on] allowed
]

show-ai-permissions: func [enabled? allowed /local names] [
    names: collect [foreach ability allowed [keep form ability]]
    set-face face-of 'let-llm enabled?
    repeat at length? ability-boxes [
        set-face face-of ability-boxes/:at true? find names ability-words/:at
    ]
    if workbench/remote? [
        workbench/ai-enabled?: enabled?
        workbench/ai-abilities: copy allowed
        show-ai-setup enabled?
    ]
]

watch-ai-settings: func ["Shows the switches as they are in the app's folder, when something changed them." /local as-they-are] [
    if any [not workbench/folder ai-command/is-running] [exit]
    as-they-are: attempt [query workbench/folder/:ai-settings [date size]]
    if sharing/settings-seen = as-they-are [exit]
    sharing/settings-seen: as-they-are
    show-ai-settings
]

debugger/when-worked: func [by text] [
    add-work ajoin [by ": " text]
    unless sharing/is-work-seen [
        sharing/is-work-seen: true
        choose-part 'llm-part
    ]
]

debugger/when-printed: func [text] [
    if sharing/joined [say text]
]
