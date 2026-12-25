Rebol [title: "JEBOL Devtools"]

secure (compose/deep [file [allow read] (system/options/data) allow])

do %window.reb

given: any [system/options/args []]

open-window all [given/1 to-rebol-file given/1]
run-window
