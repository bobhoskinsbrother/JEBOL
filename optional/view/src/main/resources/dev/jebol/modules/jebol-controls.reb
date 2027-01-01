REBOL [
	Title: "The controls JEBOL adds to the R3 GUI"
	Purpose: {
		Tabs, a drop-down and its menu, a switch, an outlined button, a compact
		list, a list of coloured source, a text with a status dot and a field
		that hides what is typed. LOAD-GUI
		does this file after r3-gui.reb and before jebol-material.reb, which
		gives them their Material form.
	}
	Rules: %spec/gui-look.allium
]

fontize [
	tab-label: base [
		font: [size: 13]
		para: [origin: 0x0 margin: 0x0 wrap?: false valign: 'middle]
		anti-alias: on
	]
	chosen-tab-label: tab-label [
		font: [style: 'bold]
	]
	drop-down-text: base [
		para: [origin: 8x0 margin: 28x0 wrap?: false valign: 'middle]
		anti-alias: on
	]
	menu-item: base [
		para: [origin: 8x5 margin: 8x0 wrap?: false valign: 'top]
		anti-alias: on
	]
	switch-label: base [
		para: [origin: 44x0 wrap?: false valign: 'middle]
		anti-alias: on
	]
	outline-label: centered [
		font: [size: 14 style: 'bold]
		para: [wrap?: false]
		anti-alias: on
	]
	status-label: base [
		para: [origin: 18x0 margin: 0x0 wrap?: false valign: 'middle]
		anti-alias: on
	]
]

guie/controls: context [
	light-code: [
		comment 77.91.107 string 29.99.59 literal 128.56.23
		definition 89.46.142 keyword 28.74.139 faint 105.110.120 mark 186.26.26
	]
	dark-code: [
		comment 166.179.194 string 154.222.170 literal 255.192.151
		definition 193.194.255 keyword 151.212.253 faint 145.150.160 mark 255.180.171
	]

	code-palette: func [
		"The colour of each kind of text in source, light or dark, with the look's own for plain text."
		colours [block!] plain [tuple!]
	][
		make map! append copy colours reduce ['plain plain]
	]

	text-wide: func [
		"How wide a text is in a font."
		text [string!] font-name [word!]
		/local gob fstyle
	][
		fstyle: what-font? font-name
		gob: make gob! [offset: 0x0 size: 4000x100]
		gob/text: reduce ['font fstyle/font 'para make fstyle/para [origin: 0x0 margin: 0x0] 'anti-alias fstyle/anti-alias text]
		first size-text gob
	]

	widest: func [texts [block!] font-name [word!] /local wide] [
		wide: 0
		foreach text texts [wide: max wide text-wide form text font-name]
		wide
	]

	is-place-in: func [number texts [block!]] [
		true? all [integer? number number >= 1 number <= length? texts]
	]

	set-chooser: func [
		"Gives a tab bar or a drop-down its number, or its texts."
		face [object!] word [word!] value
	][
		switch word [
			value [
				if is-place-in value face/facets/texts [face/state/value: value]
			]
			list [
				face/facets/texts: copy value
				unless is-place-in face/state/value value [face/state/value: 1]
			]
		]
	]

	choose: func [face [object!] number [integer!]] [
		if number = face/state/value [exit]
		face/state/value: number
		draw-face face
		do-face face
	]

	choose-by-key: func [
		"Chooses a text with the arrows, Home and End, and gives back any other event."
		face [object!] event [event!] /local count now number
	][
		count: length? face/facets/texts
		now: any [face/state/value 0]
		number: all [
			event/type = 'control
			count > 0
			select reduce [
				'up now - 1 'left now - 1 'down now + 1 'right now + 1 'home 1 'end count
			] event/key
		]
		unless number [return event]
		choose face max 1 min count number
		none
	]

	size-tabs: func [face [object!] /local wide high] [
		wide: 0
		foreach text face/facets/texts [
			wide: wide + (2 * get-facet face 'tab-gap) + text-wide form text get-facet face 'chosen-style
		]
		high: second get-facet face 'size
		unless select face/options 'size [set-facet face 'size as-pair wide high]
	]

	place-tabs: func [
		"Lays a tab bar's tabs in its width: closer together where it is narrow, and cut where that is not enough."
		face [object!] wide [number!]
		/local widths total count gap scale left
	][
		widths: collect [
			foreach text face/facets/texts [keep text-wide form text get-facet face 'chosen-style]
		]
		total: 0
		foreach width widths [total: total + width]
		count: max 1 length? widths
		gap: max 3 min get-facet face 'tab-gap wide - total / (2 * count)
		scale: min 1 max 0 wide - (2 * gap * count) / max 1 total
		left: 0
		face/facets/places: collect [
			foreach width widths [
				width: width * scale + (2 * gap)
				keep/only reduce [left left + width gap]
				left: left + width
			]
		]
	]

	tab-places: func [
		"Where each of a tab bar's tabs starts and ends, across it."
		face [object!]
	][
		face/facets/places
	]

	tab-at: func [face [object!] across [number!] /local number] [
		number: 0
		foreach place face/facets/places [
			number: number + 1
			if all [across >= place/1 across < place/2] [return number]
		]
		none
	]

	draw-tabs: func [
		face [object!]
		/local out size number chosen fstyle colour high
	][
		size: face/gob/size - (2 * inset-for-touch face)
		high: get-facet face 'mark-high
		number: 0
		out: compose [
			pen false
			fill-pen (get-facet face 'edge-color)
			box (as-pair 0 size/y - 1) (size)
		]
		foreach place face/facets/places [
			number: number + 1
			chosen: number = face/state/value
			fstyle: what-font? get-facet face pick [chosen-style text-style] chosen
			colour: get-facet face pick [chosen-color text-color] chosen
			if number = face/state/over [
				append out compose [
					fill-pen (get-facet face 'over-color)
					box (as-pair place/1 0) (as-pair place/2 size/y - 1)
				]
			]
			if chosen [
				append out compose [
					fill-pen (get-facet face 'mark-color)
					box (as-pair place/1 + place/3 size/y - high) (as-pair place/2 - place/3 size/y)
				]
			]
			append out compose/only [
				translate (as-pair place/1 + place/3 0)
				text (reduce [
					'font make fstyle/font [color: colour]
					'para fstyle/para
					'anti-alias fstyle/anti-alias
					form pick face/facets/texts number
				])
				reset-matrix
			]
		]
		out
	]

	menu: context [
		face: window: gob: rows: over: pressed: dragged: none
		row-high: pad: 0
		swallowing: false

		texts: does [face/facets/texts]

		row-middle: func [
			"The middle of one of the menu's rows, as a place in its window."
			number [integer!]
		][
			gob/offset + rows/offset + as-pair gob/size/x / 2 number - 0.5 * row-high + pad
		]

		is-inside: func [point [pair!]] [
			all [
				point/x >= gob/offset/x
				point/y >= gob/offset/y
				point/x < (gob/offset/x + gob/size/x)
				point/y < (gob/offset/y + gob/size/y)
			]
		]

		row-at: func [point [pair!] /local number] [
			unless is-inside point [return none]
			number: 1 + to integer! round/floor point/y - gob/offset/y - rows/offset/y - pad / row-high
			all [is-place-in number texts number]
		]

		draw-rows: func [/local out number fstyle size] [
			fstyle: what-font? get-facet face 'menu-style
			size: as-pair rows/size/x row-high
			number: 0
			out: rows/draw
			clear out
			append out [pen false]
			foreach text texts [
				number: number + 1
				append out draw-list-cell as-pair 0 number - 1 * row-high + pad size case [
					number = face/state/value [get-facet face 'menu-chosen]
					number = over [get-facet face 'menu-over]
					true [get-facet face 'menu-color]
				] fstyle form text
			]
			show-later gob
		]

		scroll: func [by [number!]] [
			rows/offset: as-pair 0 max gob/size/y - rows/size/y min 0 rows/offset/y + by
			show-later gob
		]

		see-row: func [/local top] [
			top: over - 1 * row-high + rows/offset/y
			if top < 0 [scroll 0 - top]
			if (top + row-high + (2 * pad)) > gob/size/y [scroll gob/size/y - (top + row-high + (2 * pad))]
		]

		open: func [
			"Opens the menu of a drop-down in its window, over what is there."
			opened [object!]
			/local inset top bottom full size spot
		][
			close
			if empty? opened/facets/texts [exit]
			face: opened
			inset: inset-for-touch face
			top: inset
			window: face/gob
			while [all [window/parent window/parent <> system/view/screen-gob]] [
				top: top + window/offset
				window: window/parent
			]
			row-high: get-facet face 'row-high
			pad: get-facet face 'menu-pad
			bottom: top/y + face/gob/size/y - (2 * inset/y)
			full: row-high * (length? texts) + (2 * pad)
			size: as-pair
				min window/size/x max face/gob/size/x - (2 * inset/x) 2 * 16 + widest texts get-facet face 'menu-style
				min full max top/y window/size/y - bottom
			if size/y < min full 3 * row-high [size/y: min full window/size/y]
			spot: as-pair top/x either size/y <= (window/size/y - bottom) [bottom] [top/y - size/y]
			spot: max 0x0 min spot window/size - size
			gob: make gob! [offset: 0x0 size: 1x1 data: opened]
			gob/offset: spot
			gob/size: size
			gob/draw: compose [
				pen (get-facet face 'menu-edge)
				line-width 1
				fill-pen (get-facet face 'menu-color)
				box 0.5x0.5 (size - 0.5x0.5) (get-facet face 'menu-corner)
			]
			rows: make gob! [offset: 0x0 size: 1x1 data: opened]
			rows/size: as-pair size/x full
			rows/draw: copy []
			append gob rows
			over: face/state/value
			draw-rows
			see-row
			append window gob
			show window
		]

		close: func [/local from] [
			if face [
				from: window
				remove find window gob
				if from/parent [show from]
			]
			face: window: gob: rows: over: pressed: dragged: none
		]

		take: func [number [integer!] /local opened] [
			opened: face
			close
			choose opened number
		]

		reach: func [number] [
			if number <> over [
				over: number
				draw-rows
			]
		]

		take-key: func [key] [
			switch key [
				up [reach max 1 (any [over 2]) - 1  see-row]
				down [reach min length? texts (any [over 0]) + 1  see-row]
				home [reach 1  see-row]
				end [reach length? texts  see-row]
				#"^M" #"^/" #" " [either over [take over] [close]]
				#"^[" [close]
			]
		]

		is-pointer: func [event] [
			find [down alt-down aux-down up alt-up aux-up move] event/type
		]

		is-lift: func [event] [
			find [up alt-up aux-up] event/type
		]

		takes?: func [
			"Whether an event was the menu's, which has then acted on it."
			event /local row
		][
			if swallowing [
				if is-lift event [swallowing: false  return true]
				if event/type = 'move [return true]
				swallowing: false
			]
			unless face [return false]
			unless event/window = window [
				if find [down alt-down aux-down] event/type [close]
				return false
			]
			case [
				find [down alt-down aux-down] event/type [
					either is-inside event/offset [
						pressed: event/offset
						dragged: false
						reach row-at event/offset
					][
						close
						swallowing: true
					]
					true
				]
				event/type = 'move [
					either pressed [
						if any [dragged finger-moved? event/offset - pressed] [
							dragged: true
							scroll event/offset/y - pressed/y
							pressed: event/offset
						]
					][
						reach row-at event/offset
					]
					true
				]
				is-lift event [
					row: all [pressed not dragged row-at event/offset]
					pressed: none
					if row [take row]
					true
				]
				all [event/type = 'key event/key = #"^-"] [
					close
					false
				]
				find [key control] event/type [
					take-key event/key
					true
				]
				find [key-up control-up] event/type [true]
				event/type = 'scroll-line [
					scroll event/offset/y
					true
				]
				event/type = 'scroll-page [
					scroll event/offset/y * gob/size/y
					true
				]
				find [resize close minimize maximize restore] event/type [
					close
					false
				]
				true [false]
			]
		]

		finger-moved?: func [moved [pair!]] [8 < abs moved/y]
	]

	coloured-rows: func [
		"Rows of kinds of text and the texts, as rows of colours and the texts."
		rows [block!] palette [map!]
	][
		collect [
			foreach row rows [
				either block? row [
					keep/only collect [
						foreach [kind text] row [
							keep any [select palette kind palette/plain]
							keep text
						]
					]
				][
					keep/only reduce [palette/plain form row]
				]
			]
		]
	]

	draw-code: func [face [object!] /local gob] [
		gob: sub-gob? face
		clear gob/draw
		append gob/draw [pen false]
		draw-list-column face coloured-rows choose-list-rows face get-facet face 'palette 2x2
		foreach number face/state/selected [color-list-cell face number false]
		show-later face
	]

	source: context [
		gaps: charset " ^-^M"
		delimiters: charset "[]()}"
		word-chars: complement charset [
			#" " #"^-" #"^M" #"[" #"]" #"(" #")" #"{" #"}" #"^"" #";"
		]
		digits: charset "0123456789"
		keywords: [
			"rebol" "if" "unless" "either" "case" "switch" "all" "any"
			"func" "function" "does" "has" "use" "context" "object" "make"
			"repeat" "foreach" "forall" "loop" "while" "until" "forever"
			"try" "attempt" "catch" "throw" "return" "exit" "break" "continue"
			"do" "load" "import" "quit"
		]

		braces-end: func [at [string!] quote [object!] /local ch] [
			while [not tail? at] [
				ch: first at
				at: next at
				switch ch [
					#"^^" [unless tail? at [at: next at]]
					#"{" [quote/depth: quote/depth + 1]
					#"}" [
						quote/depth: quote/depth - 1
						if zero? quote/depth [return at]
					]
				]
			]
			at
		]

		quotes-end: func [at [string!] /local ch] [
			at: next at
			while [not tail? at] [
				ch: first at
				at: next at
				case [
					ch = #"^"" [return at]
					all [ch = #"^^" not tail? at] [at: next at]
				]
			]
			at
		]

		word-kind: func [text [string!]] [
			case [
				find keywords text ['keyword]
				any [
					find ["none" "true" "false"] text
					find/match text "%"
					find text "://"
					parse text [opt ["+" | "-"] digits to end]
				] ['literal]
				#":" = last text ['definition]
				true ['plain]
			]
		]

		pieces: func [at [string!] quote [object!] /local from ch kind stop] [
			collect [
				while [not tail? at] [
					from: at
					ch: first at
					kind: case [
						positive? quote/depth [
							at: braces-end at quote
							quote/kind
						]
						ch = #";" [
							at: tail at
							'comment
						]
						any [ch = #"{" parse at [["#{" | "2#{" | "16#{" | "64#{"] to end]] [
							quote/depth: 1
							quote/kind: either ch = #"{" ['string] ['literal]
							at: braces-end next find at #"{" quote
							quote/kind
						]
						ch = #"^"" [
							at: quotes-end at
							'string
						]
						any [find/match at {%"} find/match at {#"}] [
							at: quotes-end next at
							'literal
						]
						find gaps ch [
							parse at [some gaps stop: to end]
							at: stop
							'plain
						]
						find delimiters ch [
							at: next at
							'plain
						]
						true [
							unless parse at [some word-chars stop: to end] [stop: next at]
							at: stop
							word-kind copy/part from at
						]
					]
					keep kind
					keep copy/part from at
				]
			]
		]
	]
]

colour-source: func [
	"The lines of a REBOL source as rows for a code-list, the kind of each piece of text before it. Nothing is loaded."
	source [string! block!] "The source, or its lines"
	/local quote
][
	quote: make object! [depth: 0 kind: 'string]
	collect [
		foreach line either string? source [deline/lines source] [source] [
			keep/only guie/controls/source/pieces line quote
		]
	]
]

stylize [
	tab-bar: [
		about: "Tabs: one of a list of texts, chosen by its number."
		facets: [
			tab-stop: true
			takes-arrows: true
			press-keys: []
			size: 200x28
			min-size: 80x28
			max-size: 4000x28
			all-over: true
			tab-gap: 12
			mark-high: 2
			edge-color: 170.170.170
			mark-color: 60.70.150
			over-color: 0.0.0.20
			text-color: 80.80.80
			chosen-color: 0.0.0
			text-style: 'tab-label
			chosen-style: 'chosen-tab-label
		]
		options: [
			texts: [block!]
			size: [pair!]
		]
		faced: [
			texts: []
			places: []
		]
		state: [
			value: 1
			over: none
		]
		draw: []
		actors: [
			on-key: [guie/controls/choose-by-key face arg]
			on-make: [
				guie/controls/size-tabs face
				guie/controls/place-tabs face first get-facet face 'size
			]
			on-resize: [
				face/gob/size: arg
				guie/controls/place-tabs face arg/x
			]
			on-draw: [guie/controls/draw-tabs face]
			on-over: [
				over: if arg [guie/controls/tab-at face arg/x]
				if over <> face/state/over [
					face/state/over: over
					draw-face face
				]
				none
			]
			on-click: [
				if all [arg/type = 'up number: guie/controls/tab-at face arg/offset/x] [
					guie/controls/choose face number
				]
				none
			]
			on-set: [
				guie/controls/set-chooser face arg/1 arg/2
				guie/controls/size-tabs face
				guie/controls/place-tabs face either positive? face/gob/size/x [face/gob/size/x] [first get-facet face 'size]
			]
		]
	]

	drop-down: [
		about: "One of a list of texts, chosen by its number from a menu that opens when it is pressed."
		facets: [
			tab-stop: true
			takes-arrows: true
			size: 160x26
			min-size: 60x26
			max-size: 400x26
			area-color: snow
			edge-color: 128.128.128
			arrow-color: 64.64.64
			text-style: 'drop-down-text
			text-room: 36
			menu-style: 'menu-item
			menu-color: snow
			menu-edge: 128.128.128
			menu-over: 200.200.200
			menu-chosen: sky
			menu-corner: 2
			menu-pad: 2
			row-high: 24
		]
		options: [
			texts: [block!]
			size: [pair!]
		]
		faced: [
			texts: []
			text-body: ""
			area-size: 0x0
			area-fill: none
		]
		state: [value: 1]
		draw: [
			pen edge-color
			line-width 1
			fill-pen area-fill
			box 0.5x0.5 (area-size + 1.5x1.5) 3
			translate (as-pair area-size/x - 12 area-size/y + 2 / 2)
			pen arrow-color
			line-width 2
			line-cap rounded
			line -4x-2 0x2 4x-2
			reset-matrix
		]
		actors: [
			on-key: [guie/controls/choose-by-key face arg]
			on-make: [
				unless select face/options 'size [
					size: get-facet face 'size
					set-facet face 'size as-pair
						(get-facet face 'text-room) + guie/controls/widest face/facets/texts get-facet face 'text-style
						size/y
				]
				do-style face 'on-say none
			]
			on-say: [
				face/facets/text-body: form any [pick face/facets/texts face/state/value ""]
			]
			on-draw: [
				do-style face 'on-say none
				face/facets/area-fill: get-facet face 'area-color
				arg
			]
			on-click: [
				if arg/type = 'up [guie/controls/menu/open face]
				none
			]
			on-set: [guie/controls/set-chooser face arg/1 arg/2]
		]
	]

	switch: check [
		about: "On or off at once, beside its text."
		facets: [
			text-body: "Switch"
			text-style: 'switch-label
			auto-wide: 48x4
			on-color: leaf
			off-color: 170.170.170
		]
		faced: [
			track-fill: none
			handle-at: 10x9
		]
		draw: [
			translate (as-pair 1 area-size/y + 2 - 18 / 2)
			pen false
			fill-pen track-fill
			box 0x0 36x18 9
			fill-pen snow
			circle handle-at 7
			reset-matrix
		]
		actors: [
			on-draw: [
				face/facets/track-fill: get-facet face pick [on-color off-color] true? face/state/value
				face/facets/handle-at: pick [27x9 9x9] true? face/state/value
				arg
			]
		]
	]

	outline-button: button [
		about: "Single action button of less weight than BUTTON."
		facets: [
			area-color: 0.0.0.20
			edge-color: 96.96.96
			text-style: 'outline-label
		]
		faced: [
			edge-pen: none
			layer-fill: none
		]
		draw: [
			pen edge-pen
			line-width 1
			fill-pen layer-fill
			box 0.5x0.5 (area-size + 1.5x1.5) 3
		]
		actors: [
			on-draw: [
				face/facets/edge-pen: get-facet face 'edge-color
				face/facets/layer-fill: either face/state/mode = 'up [false] [get-facet face 'area-color]
				arg
			]
		]
	]

	password-field: field [
		about: "Single line text input that shows dots, until 'hidden is set to false."
		faced: [hidden: true]
	]

	status-text: text [
		about: "A text after a dot whose colour is its tone: idle, good, busy or bad."
		facets: [
			size: 200x20
			text-style: 'status-label
			tones: [idle 128.128.128 good 46.125.50 busy 180.95.6 bad 186.26.26]
		]
		options: [
			text-body: [string!]
			size: [pair!]
		]
		faced: [
			text-body: ""
			tone: 'idle
			area-size: 0x0
			dot-fill: none
		]
		draw: [
			pen false
			fill-pen dot-fill
			circle (as-pair 6 area-size/y + 2 / 2) 5
		]
		actors: [
			on-make: [face/state/value: face/facets/text-body]
			on-draw: [
				face/facets/dot-fill: select get-facet face 'tones face/facets/tone
				arg
			]
			on-set: [
				switch arg/1 [
					value [face/state/value: face/facets/text-body: form arg/2]
					tone [if find get-facet face 'tones arg/2 [face/facets/tone: arg/2]]
				]
			]
		]
	]

	compact-list-box: text-list-box [
		about: "The rows of a compact-list."
		facets: [max-size: 4000x3000]
	]

	compact-list: text-list [
		about: "List of short texts, close together, with scrollbar."
		faced: [max-size: 4000x3000]
		content: [
			compact-list-box :list-data
			scroller
		]
	]

	code-list-box: text-list-box [
		about: "The rows of a code-list."
		facets: [
			max-size: 4000x3000
			text-style: 'code
			rich-list-items: true
			palette: guie/controls/code-palette guie/controls/light-code 28.32.40
		]
		actors: [
			on-update: [guie/controls/draw-code face]
		]
	]

	code-list: text-list [
		about: "List of lines of source, coloured: each a text, or a block of kinds and texts as COLOUR-SOURCE gives."
		faced: [max-size: 4000x3000]
		content: [
			code-list-box :list-data
			scroller
		]
	]
]
