Rebol [Title: "Put each function of the library in front of a few calls the other seeds make to it"]

arguments: system/options/args
library: dirize to file! arguments/1
calls: read/lines to file! arguments/2
calls-each: to integer! arguments/3
written-to: to file! arguments/4

encode: func [text [string!]] [trim/all enbase to binary! text 64]

definition-at: func [code [block!]] [
    case [
        not set-word? first code [none]
        all [find [func function funct closure has] second code block? third code block? fourth code] [copy/part code 4]
        all [find [does] second code block? third code] [copy/part code 3]
    ]
]

definitions: make map! []
foreach file sort read library [
    if all [%.reb = suffix? file block? code: attempt [load/all join library file]] [
        forall code [
            if definition: definition-at code [
                put definitions to word! first code reduce [file definition 0]
            ]
        ]
    ]
]

words-in: function [code [block! paren!] /into found [block!]] [
    found: any [found copy []]
    foreach value code [
        case [
            any-word? :value [append found to word! :value]
            any [block? :value paren? :value] [words-in/into value found]
            any-path? :value [if any-word? first :value [append found to word! first :value]]
        ]
    ]
    unique found
]

written: copy []
foreach line calls [
    set [seed: encoded:] split line tab
    if block? code: attempt [load/all to string! debase encoded 64] [
        foreach name words-in code [
            entry: select definitions name
            if all [entry entry/3 < calls-each not find code to set-word! name] [
                entry/3: entry/3 + 1
                append written ajoin [
                    "library/" name ":" seed tab encode mold/only/flat append copy entry/2 code
                ]
            ]
        ]
    ]
]
write/lines written-to written
prin ajoin [newline "#LIBRARY# " length? definitions " " length? written newline]
