Rebol [Title: "Run every mutant from a starting case, one line each"]

do %mutation-harness.r3

mutation-arguments: system/options/args
mutation-lines: read/lines to file! mutation-arguments/1
mutation-start: to integer! mutation-arguments/2

repeat mutation-number length? mutation-lines [
    if mutation-number >= mutation-start [
        mutation-case mutation-number last split pick mutation-lines mutation-number tab
    ]
]
prin ajoin [newline "#MUT# done" newline]
