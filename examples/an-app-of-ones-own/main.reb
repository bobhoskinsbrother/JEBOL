REBOL [title: "Notes"]

notes: 0
reminders: open notification://
reminders/awake: func [event] [
    print rejoin ["heard " event/type " " event/data]
    false
]

window: view/no-wait/options [
    text "No notes yet"
    button "Add a note" do [
        notes: notes + 1
        print rejoin ["notes " notes]
    ]
    button "Remind me" do [
        either error? reminded: try [
            write reminders [title: "Notes" body: rejoin ["You have " notes " notes"] tag: "notes"]
        ][
            print rejoin ["not reminded " reminded/id]
        ][
            print "reminded"
        ]
    ]
    button "Where am I" do [
        either error? here: try [read location://] [
            print rejoin ["not located " here/id " " here/arg1]
        ][
            print rejoin ["located " here/latitude " " here/longitude " " here/precision]
        ]
    ]
] [title: "Notes"]

find-styles: func [gob style /local found] [
    found: copy []
    foreach sub any [gob/pane []] [
        if all [object? sub/data style = select sub/data 'style] [append found sub/data]
        append found find-styles sub style
    ]
    found
]

centre-of: func [face] [second map-gob-offset/reverse face/gob face/gob/size / 2]

loop 4 [wait [gui-event-port 0]]
set [adder reminder locator] find-styles window 'button
button-at: centre-of adder
print rejoin ["button-at " button-at]
print rejoin ["button-in-window " button-at - window/offset]
print rejoin ["reminder-at " centre-of reminder]
print rejoin ["reminder-in-window " (centre-of reminder) - window/offset]
print rejoin ["locator-at " centre-of locator]
print rejoin ["locator-in-window " (centre-of locator) - window/offset]
print "open"
wait [gui-event-port reminders]
