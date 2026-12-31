Rebol [title: "The browser workbench"]

secure (compose/deep [file [allow read] (system/options/data) allow])

browser-workbench?: true
do %window.reb

open-window/browser none none
run-window
