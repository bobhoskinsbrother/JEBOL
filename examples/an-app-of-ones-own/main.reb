REBOL [title: "Notes"]

do %camera-view.reb

notes: 0
camera: none
frames: 0

show-text: func [face said] [
    face/facets/text-body: said
    draw-face face
]

say: func [said] [
    print said
    show-text status said
]

say-camera: func [said] [
    print rejoin ["camera " said]
    show-text status said
]

tell-camera: func [refused] [
    say-camera rejoin ["Camera refused: " refused/id " " any [refused/arg2 refused/arg1]]
]

reminders: open notification://
reminders/awake: func [event] [
    say rejoin ["heard " event/type " " event/data]
    false
]

window: view/no-wait/options [
    text "No notes yet"
    button "Add a note" do [
        notes: notes + 1
        print rejoin ["notes " notes]
        show-text counted rejoin [notes either notes = 1 [" note"] [" notes"]]
    ]
    button "Remind me" do [
        either error? reminded: try [
            write reminders [title: "Notes" body: rejoin ["You have " notes " notes"] tag: "notes"]
        ][
            say rejoin ["not reminded " reminded/id]
        ][
            say "reminded"
        ]
    ]
    button "Where am I" do [
        say "Finding where you are..."
        either error? here: try [read location://] [
            say rejoin ["not located " here/id " " here/arg1]
        ][
            say rejoin ["located " here/latitude " " here/longitude " " here/precision]
        ]
    ]
    button "Cameras" do [
        either error? found: try [query camera:// 'devices] [
            tell-camera found
        ][
            say-camera either empty? found ["No camera"] [
                rejoin collect [
                    foreach one found [keep rejoin [one/id ": " one/name " (" one/facing ")  "]]
                ]
            ]
        ]
    ]
    button "Start or stop the camera" do [
        either camera [
            close camera
            camera: none
            say-camera "Camera off"
        ][
            either error? opened: try [open [scheme: 'camera size: 640x480]] [
                tell-camera opened
            ][
                camera: opened
                frames: 0
                camera/awake: func [event /local cam] [
                    cam: event/port
                    if all [event/type = 'read open? cam] [
                        frames: frames + 1
                        show-picture preview copy cam
                        say-camera rejoin [
                            query cam 'name ", " query cam 'size " at " query cam 'rate
                            " a second, frame " frames
                        ]
                        show-now
                    ]
                    false
                ]
            ]
        ]
    ]
    button "Take a photo" do [
        either error? photo: try [either camera [copy camera] [read camera://]] [
            tell-camera photo
        ][
            save %photo.png photo
            say-camera rejoin ["Photo " photo/size " saved as " to-local-file clean-path %photo.png]
        ]
    ]
    text "Camera off"
    camera-view
] [title: "Notes"]

find-styles: func [gob style /local found] [
    found: copy []
    foreach sub any [gob/pane []] [
        if all [object? sub/data style = select sub/data 'style] [append found sub/data]
        append found find-styles sub style
    ]
    found
]

on-screen: func [face place] [window/offset + second map-gob-offset/reverse face/gob place]
centre-of: func [face] [on-screen face face/gob/size / 2]
far-corner-of: func [face] [on-screen face face/gob/size]

loop 4 [wait [gui-event-port 0]]
set [adder reminder locator lister switcher snapper] find-styles window 'button
set [counted status] find-styles window 'text
preview: first find-styles window 'camera-view
button-at: centre-of adder
print rejoin ["button-at " button-at]
print rejoin ["button-in-window " button-at - window/offset]
print rejoin ["reminder-at " centre-of reminder]
print rejoin ["reminder-in-window " (centre-of reminder) - window/offset]
print rejoin ["locator-at " centre-of locator]
print rejoin ["locator-in-window " (centre-of locator) - window/offset]
print rejoin ["cameras-at " centre-of lister]
print rejoin ["cameras-in-window " (centre-of lister) - window/offset]
print rejoin ["camera-at " centre-of switcher]
print rejoin ["camera-in-window " (centre-of switcher) - window/offset]
print rejoin ["photo-at " centre-of snapper]
print rejoin ["photo-in-window " (centre-of snapper) - window/offset]
print rejoin ["preview-corner-at " far-corner-of preview]
print "open"
wait [gui-event-port reminders]
