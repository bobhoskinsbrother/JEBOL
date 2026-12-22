Rebol [Title: "IMAGE-DIFF over a rectangle, inside the pictures and past their edges"]

show: func [label [string!] answer [any-type!]] [
	print [label "|" case [
		error? :answer [mold/flat reduce ['error answer/id answer/arg1]]
		true [mold/flat :answer]
	]]
]

probe-each: func [probes [block!] /local label code] [
	foreach [label code] probes [show label try code]
]

i1: make image! [2x2 0.0.0]
i2: make image! [2x2 255.255.255]
i1/1: 255.255.255
i1/2: 255.255.255

probe-each [
	"diff whole"                  [image-diff i1 i2]
	"diff 0x0 1x1"                [image-diff/part i1 i2 0x0 1x1]
	"diff 0x0 1x2"                [image-diff/part i1 i2 0x0 1x2]
	"diff 0x0 1x3 past bottom"    [image-diff/part i1 i2 0x0 1x3]
	"diff 0x0 3x1 past right"     [image-diff/part i1 i2 0x0 3x1]
	"diff 0x0 3x3 past both"      [image-diff/part i1 i2 0x0 3x3]
	"diff 1x0 1x3 past bottom"    [image-diff/part i1 i2 1x0 1x3]
	"diff 0x1 2x2 past bottom"    [image-diff/part i1 i2 0x1 2x2]
	"diff 1x1 5x5 past both"      [image-diff/part i1 i2 1x1 5x5]
	"diff 0x0 2x2 exactly"        [image-diff/part i1 i2 0x0 2x2]
	"diff 1x0 1x2"                [image-diff/part i1 i2 1x0 1x2]
	"diff 2x2 -1x-2"              [image-diff/part i1 i2 2x2 -1x-2]
	"diff 2x2 -3x-3"              [image-diff/part i1 i2 2x2 -3x-3]
	"diff -1x0 2x2"               [image-diff/part i1 i2 -1x0 2x2]
	"diff 0x0 0x2 zero"           [image-diff/part i1 i2 0x0 0x2]
	"diff 3x0 1x2 outside"        [image-diff/part i1 i2 3x0 1x2]
	"diff 0x2 1x2 outside"        [image-diff/part i1 i2 0x2 1x2]
]
