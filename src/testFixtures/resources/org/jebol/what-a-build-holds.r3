Rebol []

list: func [kind [string!] names [block!]][
	foreach name names [print ajoin [kind tab name]]
]

list "lib" words-of system/contexts/lib
list "sys" words-of system/contexts/sys
list "scheme" words-of system/schemes
list "codec" words-of system/codecs

foreach [name held] body-of system/modules [
	unless url? held [list "module" reduce [to word! name]]
]

foreach name words-of system/catalog [
	held: get in system/catalog name
	if block? :held [
		foreach item held [
			if any-word? :item [list ajoin ["catalog/" name] reduce [to word! item]]
		]
	]
]

foreach base [2 16 36 64 85] [
	unless error? try [enbase "abc" base] [list "base" reduce [base]]
]

unless error? try [rc4/key #{0102}] [list "works" [rc4]]
