Rebol [Title: "One mutant, run apart from the others"]

mutation-evaluate: func [code [block!]] [do code]

mutation-words-without-value: func [code [block! paren!] found [block!] /local after-writer] [
    after-writer: false
    foreach value code [
        if all [after-writer any-word? :value] [append found to word! :value]
        after-writer: all [word? :value find [copy set] :value]
        case [
            any-word? :value [unless value? to word! :value [append found to word! :value]]
            any [block? :value paren? :value] [mutation-words-without-value value found]
            any-path? :value [mutation-words-without-value to block! :value found]
        ]
    ]
    found
]

mutation-isolate: func [code [block!] /local names spec holder outside] [
    names: union collect-words/set/deep code mutation-words-without-value code copy []
    spec: copy []
    foreach name names [append spec to set-word! name]
    append spec none
    holder: construct spec
    foreach name names [
        name: to word! name
        if all [outside: in system/contexts/lib name any-function? get/any outside] [
            put holder name get/any outside
        ]
    ]
    bind code holder
    code
]

mutation-mold: func [value [any-type!] /local molded] [
    if any [port? :value handle? :value] [return ""]
    if event? :value [
        value: reduce [value/type value/gob value/offset value/key value/flags value/code value/data]
    ]
    molded: try [mold/all/part :value 600]
    if error? molded [return ajoin ["unmoldable " molded/id]]
    replace/all molded #"^/" "\n"
    foreach break-in-line [#"^M" #"^-"] [replace/all molded break-in-line " "]
    molded
]

mutation-calls: func [where [any-type!] /local harness] [
    unless block? :where [return :where]
    foreach caller [mutation-evaluate mutation-isolate mutation-outcome] [
        if harness: find where caller [return copy/part where harness]
    ]
    where
]

mutation-describe: func [raised [error!]] [
    ajoin [
        "error " raised/type "/" raised/id
        " #| " mutation-mold :raised/arg1
        " #| " mutation-mold :raised/arg2
        " #| " mutation-mold :raised/arg3
        " #| " mutation-mold :raised/near
        " #| " mutation-mold mutation-calls raised/where
    ]
]

mutation-outcome: func [encoded [string!] /local code result] [
    set/any 'result try [code: load/all to string! debase encoded 64]
    unless error? :result [
        mutation-isolate code
        set/any 'result try [mutation-evaluate code]
    ]
    either error? :result [
        mutation-describe result
    ] [
        ajoin ["value " mold type? :result " " mutation-mold :result]
    ]
]

mutation-printed: false

mutation-report: func [number [integer!] outcome [string!]] [
    prin ajoin [newline "#MUT# " number " " outcome newline]
    mutation-printed: true
]

mutation-case: func [number [integer!] encoded [string!]] [
    mutation-printed: false
    catch [loop 1 [try [mutation-report number mutation-outcome encoded]]]
    unless mutation-printed [mutation-report number "escaped"]
    foreach left-behind skip words-of system/contexts/user mutation-own-words [mutation-restore left-behind]
]

mutation-restore: func [word [word!] /local outside] [
    try [
        either outside: in system/contexts/lib word [
            set/any word get/any outside
        ] [
            unset word
        ]
    ]
]

mutation-own-words: 0
mutation-own-words: length? words-of system/contexts/user
