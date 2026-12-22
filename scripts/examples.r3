Rebol [Title: "Time complete jobs on the source gallery, Material palettes and Alice"]

import 'soundex

gallery: copy []
foreach file sort read %../corpus/sources/ [
    if %.r = suffix? file [
        repend gallery [file load join %../corpus/sources/ file]
    ]
]

index-block: func [items names] [
    foreach item items [
        case [
            set-word? item [append names form to word! item]
            any-block? item [index-block item names]
        ]
    ]
]

source-index: func [/local index names] [
    index: copy []
    foreach [file items] gallery [
        names: copy []
        index-block items names
        repend index [file sort unique names]
    ]
    mold index
]

resources: %../src/testFixtures/resources/
colours: skip read/lines %../optional/view/src/testFixtures/resources/material/tonal-spot-light.txt 2
palette-json: func [/local palettes fields] [
    palettes: make map! []
    foreach line colours [
        fields: split line " "
        unless select palettes fields/1 [put palettes fields/1 make map! []]
        put select palettes fields/1 fields/2 fields/3
    ]
    to-json palettes
]

book: to string! decompress read join resources %rebol-suite/units/files/alice29.txt.gz 'gzip
letters: charset [#"a" - #"z" #"A" - #"Z"]
chapter: copy/part book find book "CHAPTER II"
vocabulary: unique parse chapter [collect [any [copy token some letters keep (token) | skip]]]
phonetic-index: func [/local groups code] [
    groups: make map! []
    foreach term vocabulary [
        code: soundex term
        unless select groups code [put groups code copy []]
        append select groups code term
    ]
    mold groups
]

measure: func [job copies /local start elapsed result] [
    start: stats/timer
    loop copies [result: do job]
    elapsed: stats/timer - start
    print [job to integer! elapsed / 0:00:00.000001 length? result checksum to binary! result 'sha256]
]

loop any [all [value? 'rounds rounds] 10] [
    measure 'source-index 4
    measure 'palette-json 1
    measure 'phonetic-index 4
]
