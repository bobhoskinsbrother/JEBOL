REBOL [title: "Shop" name: shop version: 1.0.0]
print ["args" mold system/options/args]
stop-now?: false
rest: 0
while [rest < 100000000] [
    rest: rest + 1
    if stop-now? [break]
]
print "left the loop"
