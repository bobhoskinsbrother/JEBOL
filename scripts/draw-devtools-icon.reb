REBOL [
    title: "Draw the dev tools' icon"
    purpose: "Writes tools/devtools-app/app/icon.png, the O of JEBOL's logo, 1024 pixels square"
]

import blend2d

icon: make image! [1024x1024 0.0.0]
draw icon [
    pen off
    fill-pen 255.255.255
    circle 512x512 338
    fill-pen 0.0.0
    circle 512x512 234
    fill-pen 255.255.255
    circle 512x512 135
]
save %../tools/devtools-app/app/icon.png icon
