Rebol [Title: "Mutate each seed, one value at a time"]

arguments: system/options/args
seeds: read/lines to file! arguments/1
excluded: copy []
foreach line read/lines to file! arguments/2 [
    if all [not empty? line #"#" <> first line] [append excluded to word! first split line tab]
]
per-seed: to integer! arguments/3
written-to: to file! arguments/4

boundaries: load/all {
    none true false 0 -1 1 -2 2147483648 -2147483649 "" [] #{} 0.0 1x1 'a #"a" %f + [continue] [break]
}
operators: [+ - * / = <> < > and or]

encode: func [text [string!]] [trim/all enbase to binary! text 64]

positions: function [code [block!]] [
    found: copy []
    walk: func [series prefix /local value] [
        repeat index length? series [
            append/only found append copy prefix index
            set/any 'value pick series index
            if any [block? :value paren? :value] [walk value append copy prefix index]
        ]
    ]
    walk code copy []
    found
]

locate: function [code [block!] path [block!]] [
    series: code
    foreach index copy/part path (length? path) - 1 [series: pick series index]
    at series last path
]

candidates: function [code [block!]] [
    found: copy []
    foreach path positions code [
        spot: locate code path
        set/any 'value first spot
        foreach plain [delete duplicate paren block] [append/only found reduce [path plain 0]]
        unless tail? next spot [append/only found reduce [path 'swap 0]]
        repeat which length? boundaries [append/only found reduce [path 'replace which]]
        if all [any [block? :value paren? :value] 1 = length? :value] [
            append/only found reduce [path 'unwrap 0]
        ]
        if any-word? :value [
            foreach kind [word! set-word! get-word! lit-word!] [
                unless kind = type?/word :value [append/only found reduce [path 'form kind]]
            ]
        ]
        repeat which length? operators [
            append/only found reduce [path 'before which]
            append/only found reduce [path 'after which]
        ]
    ]
    found
]

wrap-in: func [kind [datatype!] value [any-type!] /local wrapped] [
    wrapped: make kind 1
    append/only wrapped :value
    wrapped
]

mutate: function [code [block!] candidate [block!]] [
    mutant: copy/deep code
    spot: locate mutant candidate/1
    set/any 'value first spot
    argument: candidate/3
    switch candidate/2 [
        delete [remove spot]
        duplicate [insert/only spot :value]
        swap [change/only spot first next spot change/only next spot :value]
        replace [
            fresh: pick boundaries argument
            if series? :fresh [fresh: copy :fresh]
            change/only spot :fresh
        ]
        paren [change/only spot wrap-in paren! :value]
        block [change/only spot wrap-in block! :value]
        unwrap [change/only spot first :value]
        form [change spot to get argument :value]
        before [insert spot pick operators argument]
        after [insert next spot pick operators argument]
    ]
    mutant
]

uses-excluded?: function [code [block! paren!]] [
    foreach value code [
        case [
            url? :value [return true]
            any-word? :value [if find excluded to word! :value [return true]]
            any [block? :value paren? :value] [if uses-excluded? value [return true]]
            any-path? :value [if uses-excluded? to block! :value [return true]]
        ]
    ]
    false
]

random/seed 20261221
written: copy []
seen: make map! []
kept: 0
foreach line seeds [
    parts: split line tab
    code: attempt [load/all to string! debase parts/2 64]
    if all [block? code not empty? code not uses-excluded? code] [
        kept: kept + 1
        if per-seed = 0 [append written line]
        seen/(mold/only code): true
        pool: candidates code
        picked: 0
        while [all [picked < per-seed not empty? pool]] [
            candidate: take at pool random length? pool
            mutant: mutate code candidate
            text: mold/only mutant
            if all [not empty? mutant not uses-excluded? mutant not seen/:text] [
                seen/:text: true
                picked: picked + 1
                append written ajoin [parts/1 tab mold/flat candidate tab encode text]
            ]
        ]
    ]
]
write/lines written-to written
prin ajoin [newline "#SEEDS# " length? seeds " " kept " " length? written newline]
