Rebol [title: "Read-only REBOL source colouring"]

source-gaps: charset " ^-^M"
source-delimiters: charset "[]()}"
source-word-chars: complement charset [
    #" " #"^-" #"^M" #"[" #"]" #"(" #")" #"{" #"}" #"^"" #";"
]
source-digits: charset "0123456789"
source-keywords: [
    "rebol" "if" "unless" "either" "case" "switch" "all" "any"
    "func" "function" "does" "has" "use" "context" "object" "make"
    "repeat" "foreach" "forall" "loop" "while" "until" "forever"
    "try" "attempt" "catch" "throw" "return" "exit" "break" "continue"
    "do" "load" "import" "quit"
]

braced-source-end: func [at [string!] quote [object!] /local ch] [
    while [not tail? at] [
        ch: first at
        at: next at
        switch ch [
            #"^^" [unless tail? at [at: next at]]
            #"{" [quote/depth: quote/depth + 1]
            #"}" [
                quote/depth: quote/depth - 1
                if zero? quote/depth [return at]
            ]
        ]
    ]
    at
]

quoted-source-end: func [at [string!] /local ch] [
    at: next at
    while [not tail? at] [
        ch: first at
        at: next at
        case [
            ch = #"^"" [return at]
            all [ch = #"^^" not tail? at] [at: next at]
        ]
    ]
    at
]

source-word-tone: func [text [string!]] [
    case [
        find source-keywords text ['keyword]
        any [
            find ["none" "true" "false"] text
            find/match text "%"
            find text "://"
            parse text [opt ["+" | "-"] source-digits to end]
        ] ['literal]
        #":" = last text ['definition]
        true ['plain]
    ]
]

source-line-tones: func [at [string!] quote [object!] /local from ch tone end-of-span] [
    collect [
        while [not tail? at] [
            from: at
            ch: first at
            tone: case [
                positive? quote/depth [
                    at: braced-source-end at quote
                    quote/tone
                ]
                ch = #";" [
                    at: tail at
                    'comment
                ]
                any [ch = #"{" parse at [["#{" | "2#{" | "16#{" | "64#{"] to end]] [
                    quote/depth: 1
                    quote/tone: either ch = #"{" ['string] ['literal]
                    at: braced-source-end next find at #"{" quote
                    quote/tone
                ]
                ch = #"^"" [
                    at: quoted-source-end at
                    'string
                ]
                any [find/match at {%"} find/match at {#"}] [
                    at: quoted-source-end next at
                    'literal
                ]
                find source-gaps ch [
                    parse at [some source-gaps end-of-span: to end]
                    at: end-of-span
                    'plain
                ]
                find source-delimiters ch [
                    at: next at
                    'plain
                ]
                true [
                    unless parse at [some source-word-chars end-of-span: to end] [
                        end-of-span: next at
                    ]
                    at: end-of-span
                    source-word-tone copy/part from at
                ]
            ]
            keep tone
            keep copy/part from at
        ]
    ]
]

read-source-tones: func [lines [block!] /local quote line] [
    quote: make object! [depth: 0 tone: 'string]
    collect [foreach line lines [keep/only source-line-tones line quote]]
]

source-palette: func [/local box background palette fstyle] [
    box: first select face-of 'source 'faces
    background: get-facet box 'area-color
    palette: make map! either (background/1 + background/2 + background/3) < 384 [
        [plain 235.238.245 comment 166.179.194 string 154.222.170
         literal 255.192.151 definition 193.194.255 keyword 151.212.253]
    ] [
        [plain 28.32.40 comment 77.91.107 string 29.99.59
         literal 128.56.23 definition 89.46.142 keyword 28.74.139]
    ]
    fstyle: face-font? box
    if fstyle/font/color [palette/plain: fstyle/font/color]
    palette
]

coloured-source-row: func [prefix [string!] spans [block!] palette [map!] /local tone text] [
    collect [
        keep palette/plain
        keep prefix
        foreach [tone text] spans [
            keep palette/:tone
            keep text
        ]
    ]
]
