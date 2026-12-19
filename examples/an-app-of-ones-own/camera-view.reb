REBOL [title: "A picture drawn as large as fits its box, centred, its shape kept"]

load-gui

stylize [
    camera-view: image [
        about: "An image drawn as large as fits, centred, its shape kept."
        facets: [
            size: 640x480
            min-size: 160x120
            max-size: 640x480
        ]
        faced: [
            img: make image! 50x50
            fit-from: 0x0
            fit-to: 0x0
        ]
        draw: [
            pen edge-color
            line-width edge-size
            box 1x1 area-size 3
            clip 0x0 area-size
            translate picture-origin
            scale picture-zoom picture-zoom
            image img fit-from fit-to
        ]
    ]
]

show-picture: func [face picture /local box scale shown] [
    face/facets/img: picture
    box: face/facets/area-size
    scale: min box/x / picture/size/x box/y / picture/size/y
    shown: picture/size * scale
    face/facets/fit-from: box - shown / 2
    face/facets/fit-to: face/facets/fit-from + shown
    draw-face face
]
