REBOL [
    title: "Draw the dev tools' icons"
    purpose: "Writes the O of JEBOL's logo as the icon of the dev tools' app, 1024 pixels square, and of the VS Code extension, 256"
]

import blend2d

draw-icon: func [size [integer!] /local icon middle] [
    icon: make image! reduce [as-pair size size 0.0.0]
    middle: as-pair size / 2 size / 2
    draw icon compose [
        pen off
        fill-pen 255.255.255
        circle (middle) (size * 0.33)
        fill-pen 0.0.0
        circle (middle) (size * 0.33 * 90 / 130)
        fill-pen 255.255.255
        circle (middle) (size * 0.33 * 52 / 130)
    ]
    icon
]

save %../tools/devtools-app/app/icon.png draw-icon 1024
save %../tools/editors/vscode-jebol/icon.png draw-icon 256
