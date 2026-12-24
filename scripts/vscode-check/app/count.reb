REBOL [title: "Count"]

double: func [n [integer!]] [
    result: n * 2
    result
]

total: 0
repeat i 3 [
    total: total + double i
    print ["round" i "total" total]
]
print ["done" total]
