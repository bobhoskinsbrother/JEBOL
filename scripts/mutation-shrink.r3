Rebol [Title: "Write every smaller version of each case, with a run of its values left out"]

arguments: system/options/args
cases: read/lines to file! arguments/1
written-to: to file! arguments/2

encode: func [text [string!]] [trim/all enbase to binary! text 64]

blocks-within: function [code [block!]] [
    found: copy [[]]
    walk: func [series prefix /local value] [
        repeat index length? series [
            set/any 'value pick series index
            if any [block? :value paren? :value] [
                append/only found append copy prefix index
                walk value append copy prefix index
            ]
        ]
    ]
    walk code copy []
    found
]

reach: func [code [block!] path [block!]] [
    foreach index path [code: pick code index]
    code
]

lengths-to-leave-out: function [length [integer!]] [
    found: copy []
    while [length > 0] [append found length length: to integer! length / 2]
    found
]

written: copy []
foreach line cases [
    parts: split line tab
    code: any [attempt [load/all to string! debase parts/2 64] []]
    seen: make map! []
    foreach path blocks-within code [
        whole: length? reach code path
        foreach left-out lengths-to-leave-out whole [
            for start 1 whole left-out [
                smaller: copy/deep code
                remove/part at reach smaller path start left-out
                text: mold/only/flat smaller
                unless any [empty? smaller seen/:text] [
                    seen/:text: true
                    append written ajoin [parts/1 tab "[]" tab encode text]
                ]
            ]
        ]
    ]
]
write/lines written-to written
prin ajoin [newline "#SMALLER# " length? written newline]
