REBOL [
	title: "Codec: Quite OK Image"
]

system/codecs/qoi/title: {Quite OK Image}
system/codecs/qoi/type: 'image
system/codecs/qoi/suffixes: [%.qoi]
append system/catalog/file-types [%.qoi qoi]
