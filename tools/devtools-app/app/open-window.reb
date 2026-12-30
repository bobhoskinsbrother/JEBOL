Rebol [title: "The workbench as a client of the local service"]

secure (compose/deep [file [allow read] (system/options/data) allow])

do %window.reb

given: any [system/options/args []]
open-owner-workbench all [given/1 to-rebol-file given/1] all [given/2 to-rebol-file given/2]
