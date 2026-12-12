REBOL [title: "A window that shows the gestures it hears"]

load-gui

zoomed: 1.0
turned: 0.0

stylize [
    status-line: text [
        about: "A line of text a script sets with SET-FACE."
        facets: [size: 600x24 max-size: 2000x24]
        actors: [
            on-set: [
                face/facets/text-body: form any [arg/2 ""]
                show-later face
            ]
        ]
    ]
    gesture-pad: box [
        about: "A box that says each zoom and rotation it takes."
        actors: [
            on-zoom: [
                set 'zoomed zoomed * arg/data
                say rejoin ["zoom " round/to arg/data 0.001 "  total " round/to zoomed 0.01 "  flags " mold any [arg/flags []]]
            ]
            on-rotate: [
                set 'turned turned + arg/data
                say rejoin ["rotate " round/to arg/data 0.1 "  total " round turned " degrees clockwise"]
            ]
        ]
    ]
]

checkered: make image! 300x200
repeat y 200 [
    repeat x 300 [
        poke checkered as-pair x y either even? (to integer! x - 1 / 20) + (to integer! y - 1 / 20) [255.180.60] [40.60.120]
    ]
]

face-named: func [window name /local found walk] [
    walk: func [gob] [
        foreach sub any [gob/pane []] [
            if all [object? sub/data name = select sub/data 'name] [found: sub/data]
            walk sub
        ]
    ]
    walk window
    found
]

go [page 1]
go [page 2]
go [page 3]

checking: view/no-wait [
    title "Gesture Check"
    text "1. Pinch and turn two fingers on the grey box: the line below says what it heard." 600x24
    text "2. Pinch and turn two fingers on the checkered picture: it zooms and turns." 600x24
    text "3. Swipe right with three fingers: back a page. Swipe left: forward." 600x24
    text "4. Ctrl and the wheel over the grey box: a zoom with the control flag." 600x24
    heard: status-line "Nothing heard yet."
    place: status-line "History: at [page 3]"
    pad: gesture-pad 600x200
    picture: image 300x200
]

say: func [line] [
    print line
    set-face face-named checking 'heard line
]

picture: face-named checking 'picture
picture/facets/img: checkered
draw-face picture

handle-events [
    name: 'gesture-check
    priority: 90
    do-event: func [event] [
        if find [back forward] event/type [
            say rejoin [form event/type " to " mold event/data]
            set-face face-named checking 'place rejoin ["History: at " mold current-place]
        ]
        event
    ]
]
