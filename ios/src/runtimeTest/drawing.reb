system/view/screen-gob/color: 0.0.0
held: make image! reduce [2x2 #{FF000000FF000000FFFFFFFF}]
panel: make gob! [size: 320x240 color: 30.34.44]
pictured: make gob! [offset: 10x10 size: 200x120]
pictured/draw: compose [
    pen off grad-pen linear 0x0 0 50 [255.0.0 0.0.255] box 0x0 50x50
    fill-pen off pen 244.196.66 line-width 3 line-pattern 96.198.128 6 4 line 0x60 190x60
    push [translate 60x0 rotate 15 fill-pen 96.198.128 pen off circle 30x30 20]
    image (held) 150x70
    clip 100x0 180x40 fill-pen 232.93.74 pen off box 90x0 200x100
]
append panel pictured
captioned: make gob! [offset: 10x150 size: 300x40]
captioned/text: compose [font (make object! [size: 16 color: 255.255.255]) "Grüße, café 🙂"]
append panel captioned
view/no-wait panel
