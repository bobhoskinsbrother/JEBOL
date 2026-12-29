Rebol [title: "The workbench as a client of the local service"]

secure (compose/deep [file [allow read] (system/options/data) allow])

do %window.reb
do %owner-link.reb

given: any [system/options/args []]
opened: owner-link/connect
if string? opened [print opened quit/return 1]
open-window/through all [given/1 to-rebol-file given/1] all [given/2 to-rebol-file given/2]
run-window
