REBOL [
    Title: "JEBOL prelude"
    Purpose: {
        The half of the standard library that is written in REBOL.

        A function belongs here when it can be said in REBOL. It belongs
        in Java only when it reaches something the language cannot:
        machine arithmetic, the reader, the evaluator itself.

        Nothing tells a caller which layer a function came from, so a
        function may move between them without any script noticing.
    }
]

rejoin: func [
    "Reduces a block and runs the results together into one value."
    block [block!]
][
    if empty? block [return block]
    ajoin block
]

spec-of:   func ["A function's declared interface." value] [reflect :value 'spec]
words-of:  func ["The words a value holds." value] [reflect :value 'words]
types-of:  func ["The datatypes a function accepts." value] [reflect :value 'types]
title-of:  func ["A function's title." value] [reflect :value 'title]

to-block:   func ["A value as a block." value] [to block! :value]
to-decimal: func ["A value as a decimal." value] [to decimal! :value]
to-string:  func ["A value as a string." value] [to string! :value]
to-word:    func ["A value as a word." value] [to word! :value]

keys-of:    func ["The keys a map holds." value] [reflect :value 'words]
values-of:  func ["The values a value holds." value] [reflect :value 'values]
body-of:    func ["A function's body." value] [reflect :value 'body]

join: func [
    "Concatenates values."
    value "Base value"
    rest "Value or block of values"
][
    append either series? :value [copy value] [form :value] reduce :rest
]

collect: func [
    "Evaluates a block and answers what KEEP put aside while it ran."
    body [block!]
    /local gathered keep
][
    gathered: copy []
    keep: func [
        "Puts a value aside for the COLLECT around this one."
        value
        /only "Keep a block whole rather than spreading it"
    ][
        either all [block? :value not only]
            [insert tail gathered value]
            [insert/only tail gathered :value]
        :value
    ]
    do bind body 'keep
    gathered
]

closure: :func

use [name spelling] [
    foreach type system/catalog/datatypes [
        spelling: head remove back tail form type
        unless find [
            "end" "unset" "none" "native" "action" "rebcode" "op" "frame"
            "task" "handle" "struct" "library" "utype" "java-object"
        ] spelling [
            name: bind/new to word! rejoin ["to-" spelling] 'to
            set name make function! reduce [
                reduce [
                    rejoin ["Converts to " spelling "! value."]
                    'value
                ]
                reduce ['to type to get-word! 'value]
            ]
        ]
    ]
]

has: func [
    "A function with local names and no arguments."
    vars [block!] "The names that are local to it"
    body [block!] "What it does"
][
    make function! reduce [head insert copy/deep vars /local  copy/deep body]
]

all-of: func [
    "True when every value passes the test, none when one does not."
    'word [word! block!] "The name to set each time"
    data [series! any-object! map! none!] "What to walk"
    test [block!] "The test"
    /local failed
][
    if none? data [return none]
    failed: false
    foreach (word) data compose/deep [
        unless (to paren! test) [failed: true break]
    ]
    either failed [none] [true]
]

any-of: func [
    "The first value that passes the test, or none if none does."
    'word [word! block!] "The name to set each time"
    data [series! any-object! map! none!] "What to walk"
    test [block!] "The test"
    /local found
][
    if none? data [return none]
    found: none
    foreach (word) data compose/deep [
        if (to paren! test) [found: (to get-word! word) break]
    ]
    found
]

wrap: func [
    "Evaluates a block with every set-word in it made local to the block."
    body [block!] "What to evaluate"
][
    do bind/copy/set body make object! 0
]

funco: func [
    "Builds a function without copying its spec or body."
    spec [block!] "Its interface"
    body [block!] "What it does"
][
    make function! reduce [spec body]
]

map: func [
    "A map made from a block of keys and values."
    val "What to make it from"
][
    make map! :val
]

script?: func [
    "The start of a script header in some source, or none if there is none."
    source [binary! string!]
][
    find-script either string? source [to binary! source] [source]
]

dirize: func [
    "A copy of the path that names a directory, with a slash at its end."
    path [file! string! url!]
][
    path: copy path
    if slash <> last path [append path slash]
    path
]

undirize: func [
    "A copy of the path with any slash at its end taken off."
    path [file! string! url!]
][
    path: copy path
    if #"/" = last path [clear back tail path]
    path
]

suffix?: func [
    "The suffix of a file name, or none if it has none."
    path [file! url! string!]
][
    all [
        path: find/last path #"."
        not find path #"/"
        to file! copy path
    ]
]

clos: func [
    "Defines a closure: a function whose names outlive the call."
    spec [block!] "Its interface"
    body [block!] "What it does"
][
    make function! copy/deep reduce [spec body]
]

split-path: func [
    "The directory and the name at the end of a path, as two values."
    target [file! url! string!] "The path to split"
    /local names-a-directory trimmed slash-at
][
    if find ["/" "." ".." "./" "../"] to string! target [
        return reduce [dirize copy target to file! ""]
    ]
    names-a-directory: #"/" = last target
    trimmed: either names-a-directory [copy/part target back tail target] [copy target]
    slash-at: find/last trimmed #"/"
    either slash-at [
        reduce [
            to file! copy/part trimmed next slash-at
            to file! either names-a-directory
                [join copy next slash-at "/"]
                [copy next slash-at]
        ]
    ] [
        reduce [
            %./
            to file! either names-a-directory [join trimmed "/"] [trimmed]
        ]
    ]
]

clean-path: func [
    "A path with the double slashes, the dots and the double dots worked out."
    file [file! url! string!] "The path to clean"
    /only "Leave a relative path relative"
    /dir "Put a slash at the end if there is not one"
    /local text absolute kept part
][
    text: to string! file
    absolute: #"/" = first text
    unless any [only absolute] [
        text: join to string! what-dir text
        absolute: #"/" = first text
    ]
    kept: copy []
    foreach part split text "/" [
        case [
            any [part = "" part = "."] []
            part = ".." [unless empty? kept [take/last kept]]
            true [append kept part]
        ]
    ]
    text: copy either absolute ["/"] [""]
    foreach part kept [append append text part "/"]
    unless any [dir empty? kept] [remove back tail text]
    to file! text
]

system/standard/enum: make object! [
    title*: none

    assert: func [
        "Fails unless the value is one of the enumeration's."
        value [integer!]
    ][
        unless find values-of self value [
            cause-error 'script 'invalid-value-for reduce [value title*]
        ]
        true
    ]

    name: func [
        "The name of a value in the enumeration, or none."
        value [integer!]
        /local pos
    ][
        all [
            pos: find values-of self value
            pick words-of self index? pos
        ]
    ]
]

enum: func [
    "An enumeration object built from names and values."
    spec [block!] "The names, each with a value or without one"
    title [string! word!] "What the enumeration is called"
    /local next-value built at name
][
    next-value: 0
    built: copy []
    at: spec
    while [not tail? at] [
        name: first at
        unless any-word? name [
            cause-error 'script 'invalid-data reduce [at]
        ]
        at: next at
        if all [not tail? at  not any-word? first at] [
            next-value: to integer! first at
            at: next at
        ]
        repend built [to set-word! to word! name next-value]
        next-value: next-value + 1
    ]
    built: make system/standard/enum built
    built/title*: title
    built
]
