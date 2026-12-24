Rebol [
    Title: "What RESIZE makes of a picture, with each filter, size and blur"
    Purpose: "Run by a real R3 it writes probes.txt; run by JEBOL it must print the same"
]

photo: make image! 7x5
repeat n 35 [photo/:n: to tuple! reduce [(n * 37) % 256 (n * n * 3) % 256 (n * 91 + 40) % 256]]

glass: make image! 6x7
repeat n 42 [
    glass/:n: to tuple! reduce [(n * 53) % 256 (n * 29) % 256 (n * n) % 256 (n * 71) % 256]
]

edge: make image! [8x8 0.0.0]
repeat y 8 [repeat x 4 [edge/(y - 1 * 8 + x): 255.255.255]]

show: func [name [string!] picture [image!] size filter blur /local made] [
    made: try [
        case [
            all [filter blur] [resize/filter/blur picture size filter blur]
            filter [resize/filter picture size filter]
            blur [resize/blur picture size blur]
            true [resize picture size]
        ]
    ]
    print either error? made [
        [name mold size mold filter mold blur "|" made/id mold made/arg1]
    ] [
        [name mold size mold filter mold blur "|" mold made/size trim/all enbase made/rgba 16]
    ]
]

foreach [name picture] reduce ["photo" photo "glass" glass "edge" edge] [
    foreach size [3x2 14x9 7x3 2x9 1x1] [
        foreach filter append copy [#(none) 0 5 13] system/catalog/filters [
            show name picture size filter none
        ]
    ]
    foreach filter [#(none) Point Triangle Gaussian Lanczos Bessel] [
        foreach blur [0.5 1.0 1.8 0 -1 50% 250] [show name picture 4x4 filter blur]
    ]
    show name picture picture/size none 1.5
    show name picture picture/size 'Box 0.9
    foreach size [3 0x4 4x0 50% 175% 2.6x3.4 5%] [show name picture size none none]
    foreach size [0 -2 0x0 -1x3 3x-1 0% -50%] [show name picture size none none]
    foreach filter [16 -1 Nonsense] [show name picture 0x0 filter none]
]
