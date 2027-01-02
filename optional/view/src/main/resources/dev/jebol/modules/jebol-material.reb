REBOL [
	Title: "JEBOL's Material 3 look for the R3 GUI"
	Purpose: {
		Restyles the 2010 GUI's styles in Material 3: the colours of a Tonal
		Spot scheme from the app's colour, light or dark, shapes without
		gradients or bevels, state layers and Material's sizes and spacing.
		LOAD-GUI does this file after r3-gui.reb. DRESS makes the styles of a
		look the first time it is used and puts them in guie/looks, and
		guie/styles keeps the 2010 ones for look r3-2010.
	}
	Rules: %spec/gui-look.allium
]

material-look: context [
	schemes: make map! 2
	dress: none

	scheme-in: func [
		"The colours of a look: dark ones for MATERIAL-DARK, and light ones for any other."
		look [word!]
		/local seed
	][
		look: either look = 'material-dark [look]['material]
		seed: select system/options 'app-colour
		any [
			select schemes look
			put schemes look either look = 'material-dark [material-scheme/dark seed][material-scheme seed]
		]
	]

	font-in: func [
		"A look's own font of a name."
		look [word!] name [word!]
	][
		either look = 'material-dark [to word! join "dark-" name][name]
	]

	name-fonts: func [
		"Definitions with the names of their fonts, those starting m-, as the look has them."
		look [word!] definitions [any-block!]
	][
		forall definitions [
			case [
				any [block? first definitions paren? first definitions][
					name-fonts look first definitions
				]
				all [
					any-word? first definitions
					find/match form to word! first definitions "m-"
				][
					change definitions to type? first definitions font-in look to word! first definitions
				]
			]
		]
		head definitions
	]

	hover: 0.08
	pressed: 0.12

	layer: func [
		"The colour of a state layer of content over base."
		base [tuple!] content [tuple!] amount [decimal!]
	][
		to tuple! reduce [
			to integer! round base/1 + (content/1 - base/1 * amount)
			to integer! round base/2 + (content/2 - base/2 * amount)
			to integer! round base/3 + (content/3 - base/3 * amount)
		]
	]

	faint: func [
		"Content as a translucent layer, for a face with no fill of its own."
		content [tuple!] amount [decimal!]
	][
		to tuple! reduce [content/1 content/2 content/3 to integer! round 255 * amount]
	]

	state-amount: func [face [object!]] [
		switch/default face/state/mode [over [hover] down [pressed]] [0.0]
	]

	filled: func [
		"A filled face's colour in its state."
		face [object!] base [tuple!] content [tuple!]
	][
		layer base content state-amount face
	]

	haloed: func [
		"The layer a face without a fill shows round its control in its state."
		face [object!] content [tuple!]
	][
		either face/state/over [faint content hover] [false]
	]

	size-choice: func [
		"A check or radio is its label's width beside its control, and 40 high."
		face [object!]
	][
		unless select face/options 'size [
			set-facet face 'size as-pair 34 + first size-text-face face 2000x100 40
		]
	]

	window-margin: either 'compact = size-class? none [16x16] [24x24]

	message-high: func [
		"How high a message's text is at a width."
		message [string!] wide [number!]
		/local text gob
	][
		text: parse-doc message
		while [find [newline #"^/"] last text] [take/last text]
		gob: make gob! [offset: 0x0]
		gob/size: as-pair wide 10000
		gob/text: text
		second size-text gob
	]

	open-requester: func [
		"Opens a requester and waits for it: its title, its message and its buttons at the right."
		title [string!] message [string!] buttons [block!]
		/local wide high size shown layout scheme
	][
		scheme: scheme-in current-look
		wide: min 312 (first system/view/screen-gob/size) - 88
		high: 4 + message-high message wide - 2
		size: as-pair wide min high 240
		shown: compose/deep/only [doc (message) options [size: (size) max-size: (size)]]
		if high > 240 [shown: reduce ['group append shown 'scroller]]
		layout: reduce ['dialog-title title]
		append layout shown
		append layout reduce ['group head insert copy buttons 'pad]
		view/modal/options layout compose [
			title: (title)
			margin: 24x24
			area-color: (scheme/surface-container-high)
		]
	]
]

material-look/dress: use [m] [
	func [
		"Makes a Material look's styles, and those the app has made, and keeps them in guie/looks."
		look [word!]
		/local styles
	][
	m: material-look/scheme-in look
	styles: copy guie/styles

	fontize material-look/name-fonts look copy/deep [
		m-body: base [
			font: [size: 14 color: (m/on-surface) space: 0.25x0]
			para: [origin: 0x0 margin: 0x0 wrap?: false valign: 'middle]
			anti-alias: on
		]
		m-body-large: m-body [
			font: [size: 16 space: 0.5x0]
		]
		m-supporting: m-body [
			font: [color: (m/on-surface-variant)]
		]
		m-label: centered [
			font: [size: 14 style: 'bold color: (m/on-primary) shadow: none space: 0.1x0]
			para: [wrap?: false]
			anti-alias: on
		]
		m-label-tonal: m-label [
			font: [color: (m/on-secondary-container)]
		]
		m-label-outlined: m-label [
			font: [color: (m/primary)]
		]
		m-title: m-body [
			font: [size: 22 space: 0x0]
			para: [valign: 'top]
		]
		m-dialog-title: m-title [
			font: [size: 24]
		]
		m-message: m-body [
			font: [color: (m/on-surface-variant)]
			para: [wrap?: true valign: 'top]
		]
		m-head-bar: m-body [
			font: [size: 22 space: 0x0]
			para: [origin: 16x0]
		]
		m-form-label: m-body [
			font: [color: (m/on-surface-variant)]
			para: [align: 'right origin: 0x0]
		]
		m-choice: m-body [
			para: [origin: 32x0]
		]
		m-field: m-body-large [
			para: [origin: 16x0 margin: 16x0]
		]
		m-area: m-body-large [
			para: [origin: 16x16 margin: 16x16 wrap?: true valign: 'top]
		]
		m-info: m-field [
			font: [color: (m/on-surface-variant)]
		]
		m-info-area: m-area [
			font: [color: (m/on-surface-variant)]
		]
		m-list-item: m-body-large [
			para: [origin: 16x17 margin: 16x0 valign: 'top]
		]
		m-compact-item: m-body [
			para: [origin: 16x9 margin: 16x0 valign: 'top]
		]
		m-menu-item: m-body [
			para: [origin: 16x11 margin: 16x0 valign: 'top]
		]
		m-code-line: m-body [
			font: [name: "courier new" size: 13 space: 0x0]
			para: [origin: 12x3 margin: 12x0 valign: 'top]
		]
		m-tab: m-label-outlined [
			para: [align: 'left]
		]
		m-drop-down: m-body [
			para: [origin: 16x0 margin: 40x0]
		]
		m-switch: m-body [
			para: [origin: 64x0]
		]
		m-status: m-body [
			para: [origin: 18x0]
		]
	]

	guie/looks-of-styles/make-among styles material-look/name-fonts look copy/deep [
		group: group [
			facets: [margin: 0x0 spacer: 8x8]
		]
		panel: panel [
			facets: [
				area-color: (m/surface-container-low)
				edge-color: none
				margin: 16x16
				spacer: 8x8
			]
			draw: [
				pen false
				fill-pen area-color
				box 0x0 (area-size + 2x2) 12
			]
			actors: [on-draw: [arg]]
		]
		backdrop: panel [
			facets: [
				area-color: (m/surface)
				outline-color: (m/primary)
				outline-halo: (m/surface)
				margin: (material-look/window-margin)
			]
			draw: [
				pen false
				fill-pen area-color
				box 0x0 size
			]
		]
		button: button [
			facets: [
				size: 96x40
				min-size: 64x40
				max-size: 400x40
				outline-corner: 23
				area-color: (m/primary)
				content-color: (m/on-primary)
				edge-color: none
				valign: 'line
				text-style: 'm-label
			]
			draw: [
				pen false
				fill-pen area-fill
				box 0x0 (area-size + 2x2) (area-size/y + 2 / 2)
			]
			actors: [
				on-make: [
					unless select face/options 'size [
						set-facet face 'size max 64x40 as-pair 48 + first size-text-face face 2000x100 40
					]
				]
				on-draw: [
					face/facets/area-fill: material-look/filled face
						get-facet face 'area-color get-facet face 'content-color
					arg
				]
			]
		]
		toggle: toggle [
			facets: [
				size: 96x40
				min-size: 64x40
				max-size: 400x40
				on-color: (m/secondary-container)
				on-content: (m/on-secondary-container)
				off-color: (m/surface)
				off-content: (m/primary)
				outline-color: (m/outline)
				valign: 'line
				text-style: 'm-label-tonal
			]
			faced: [
				edge-width: 0
				text-style: 'm-label-tonal
			]
			draw: [
				pen pen-color
				line-width edge-width
				fill-pen area-fill
				box 0.5x0.5 (area-size + 1.5x1.5) (area-size/y + 2 / 2)
			]
			actors: [
				on-make: [
					unless select face/options 'size [
						set-facet face 'size max 64x40 as-pair 48 + first size-text-face face 2000x100 40
					]
				]
				on-draw: [
					either face/state/value [
						face/facets/area-fill: material-look/filled face
							get-facet face 'on-color get-facet face 'on-content
						face/facets/pen-color: false
						face/facets/edge-width: 0
						face/facets/text-style: 'm-label-tonal
					][
						face/facets/area-fill: material-look/filled face
							get-facet face 'off-color get-facet face 'off-content
						face/facets/pen-color: get-facet face 'outline-color
						face/facets/edge-width: 1
						face/facets/text-style: 'm-label-outlined
					]
					arg
				]
			]
		]
		check: check [
			facets: [
				size: 300x40
				max-size: 2000x40
				auto-wide: 34x20
				valign: 'line
				text-style: 'm-choice
				set-color: (m/primary)
				mark-color: (m/on-primary)
				unset-color: (m/on-surface-variant)
			]
			faced: [
				box-fill: none
				box-pen: none
				box-width: 2
				mark-pen: none
				halo: none
			]
			draw: [
				translate (as-pair 2 area-size/y - 18 / 2)
				pen false
				fill-pen halo
				circle 9x9 20
				pen box-pen
				line-width box-width
				fill-pen box-fill
				box 1x1 17x17 2
				pen mark-pen
				line-width 2
				line-cap rounded
				line 4x9 8x13 14x5
				reset-matrix
			]
			actors: [
				on-make: [material-look/size-choice face]
				on-draw: [
					face/facets/halo: material-look/haloed face get-facet face 'set-color
					either face/state/value [
						face/facets/box-fill: get-facet face 'set-color
						face/facets/box-pen: false
						face/facets/mark-pen: get-facet face 'mark-color
					][
						face/facets/box-fill: false
						face/facets/box-pen: get-facet face 'unset-color
						face/facets/mark-pen: false
					]
					arg
				]
			]
		]
		radio: radio [
			facets: [
				size: 300x40
				max-size: 2000x40
				auto-wide: 34x20
				valign: 'line
				text-style: 'm-choice
				set-color: (m/primary)
				unset-color: (m/on-surface-variant)
			]
			faced: [
				ring-pen: none
				dot-fill: none
				halo: none
			]
			draw: [
				translate (as-pair 1 area-size/y - 20 / 2)
				pen false
				fill-pen halo
				circle 10x10 20
				pen ring-pen
				line-width 2
				fill-pen false
				circle 10x10 9
				pen false
				fill-pen dot-fill
				circle 10x10 5
				reset-matrix
			]
			actors: [
				on-make: [material-look/size-choice face]
				on-draw: [
					face/facets/halo: material-look/haloed face get-facet face 'set-color
					either face/state/value [
						face/facets/ring-pen: get-facet face 'set-color
						face/facets/dot-fill: get-facet face 'set-color
					][
						face/facets/ring-pen: get-facet face 'unset-color
						face/facets/dot-fill: false
					]
					arg
				]
			]
		]
		arrow-button: arrow-button [
			facets: [
				size: 40x40
				area-color: (m/surface)
				content-color: (m/on-surface-variant)
				arrow-color: (m/on-surface-variant)
			]
			draw: [
				pen false
				fill-pen area-fill
				circle center-point (area-size/y + 2 / 2)
				transform angle 0.6 0.6 0x0 center-point
				pen arrow-color
				line-width 2.5
				line-cap rounded
				line -6x3 0x-3 6x3
			]
			actors: [
				on-resize: [
					set-facet face 'area-size arg - 2
					face/facets/center-point: arg / 2
				]
				on-draw: [
					face/facets/area-fill: material-look/filled face
						get-facet face 'area-color get-facet face 'content-color
					arg
				]
			]
		]
		box: box [
			facets: [area-color: (m/surface-container-high)]
			draw: [
				pen false
				fill-pen area-color
				box 0x0 (area-size + 2x2) 12
			]
		]
		bar: box [
			facets: [
				size: 20x1
				max-size: 1000x1
				area-color: (m/outline-variant)
			]
			draw: [
				pen false
				fill-pen area-color
				box 0x0 (area-size + 2x2)
			]
		]
		div: bar [
			facets: [
				size: 1x20
				max-size: 1x1000
			]
		]
		progress: progress [
			facets: [
				size: 200x4
				max-size: 1000x4
				area-color: (m/surface-variant)
				area-fill: none
			]
			faced: [
				bar-color: (m/primary)
			]
			draw: [
				pen false
				fill-pen area-color
				box 0x0 (area-size + 2x2) 2
				fill-pen bar-color
				box 0x0 bar-size 2
			]
			actors: [
				on-make: [face/facets/bar-size: 0x4]
				on-set: [
					face/state/value: arg/2
					value: clip-face-val face
					size: face/gob/size
					face/facets/bar-size: as-pair value * size/x size/y
				]
			]
		]
		slider: slider [
			facets: [
				size: 200x20
				max-size: 1000x20
				area-color: (m/surface-variant)
				area-fill: none
			]
			faced: [
				knob-color: (m/primary)
				bias-xy: 10x0
				knob-at: 10x10
				track-up: 0x8
				track-down: 0x12
			]
			draw: [
				pen false
				fill-pen area-color
				box (track-up) (as-pair area-size/x track-down/y) 2
				fill-pen knob-color
				box (as-pair 0 track-up/y) (as-pair knob-at/x track-down/y) 2
				circle knob-at 10
			]
			actors: [
				on-resize: [
					face/gob/size: arg
					face/facets/area-size: arg
					do-style face 'on-update none
				]
				on-draw: [
					middle: face/facets/area-size/y / 2
					face/facets/knob-at: as-pair face/facets/knob-xy/x middle
					face/facets/track-up: as-pair 0 middle - 2
					face/facets/track-down: as-pair 0 middle + 2
					arg
				]
			]
		]
		scroller: scroller [
			facets: [
				back-color: (m/surface-container-high)
				area-color: (m/outline)
				arrow-color: (m/on-surface-variant)
				area-fill: (m/outline)
				over-fill: (m/on-surface-variant)
				down-fill: (m/on-surface-variant)
				btn-fill: reduce [(m/outline) (m/outline) (m/outline)]
			]
			faced: [btn-fill:]
			draw: [
				pen false
				fill-pen back-color
				box 0x0 (area-size - 1) 6
				fill-pen btn-fill/1
				box (knob-xy + 6x6) (knob-xy + knob-size - 4x4) 4
				transform angles/1 0.6 0.6 0x0 9x9
				pen arrow-color
				line-width 2.5
				line-cap rounded
				line -6x3 0x-3 6x3
				reset-matrix
				transform angles/2 0.6 0.6 0x0 (btn-xy - 2 + 9x9)
				line -6x3 0x-3 6x3
				reset-matrix
			]
		]
		text: text [
			facets: [
				size: 200x20
				max-size: 2000x20
				valign: 'line
				text-style: 'm-body
			]
		]
		title: text [
			facets: [
				size: 200x32
				max-size: 2000x32
				text-style: 'm-title
			]
		]
		dialog-title: title [
			facets: [
				size: 200x32
				max-size: 2000x32
				text-style: 'm-dialog-title
			]
		]
		label: text [
			facets: [
				size: 100x20
				min-size: 64x20
				max-size: size
				text-style: 'm-form-label
			]
		]
		head-bar: head-bar [
			facets: [
				size: 100x56
				max-size: 2000x56
				area-color: (m/surface-container)
				text-style: 'm-head-bar
			]
			draw: [
				pen false
				fill-pen area-color
				box 0x0 (area-size + 2x2) 12
			]
		]
		text-area: text-area [
			facets: [text-style: 'm-area]
		]
		doc: doc [
			facets: [text-style: 'm-message]
		]
		text-box: text-box [
			facets: [
				area-color: (m/surface)
				edge-color: (m/outline)
				focus-color: (m/primary)
				text-style: 'm-area
			]
			faced: [
				edge-pen: none
				edge-width: 1
				focused: false
			]
			draw: [
				pen edge-pen
				line-width edge-width
				fill-pen area-color
				box (edge-width / 2 * 1x1) (area-size + 2x2 - (edge-width / 2)) 4
			]
			actors: [
				on-draw: [
					either face/facets/focused [
						face/facets/edge-pen: get-facet face 'focus-color
						face/facets/edge-width: 2
					][
						face/facets/edge-pen: get-facet face 'edge-color
						face/facets/edge-width: 1
					]
					arg
				]
				on-focus: [
					face/facets/focused: true? arg
					either arg [
						unless face/state/cursor [face/state/cursor: face/facets/text-edit]
						update-text-caret face
						see-caret face
						update-scrollers face sub-gob? face
					][
						face/state/cursor: none
						clear-text-caret face
						see-caret-across face
					]
					draw-face face
					none
				]
			]
		]
		field: text-box [
			facets: [
				size: 200x56
				max-size: 2000x56
				min-size: 40x56
				area-size: none
				lines: false
				text-style: 'm-field
				input: true
			]
		]
		password-field: field [
			about: "Single line text input that shows dots, until 'hidden is set to false."
			faced: [hidden: true]
		]
		area: area [
			facets: [spacer: 0x0]
		]
		info: info [
			facets: [
				size: 200x56
				max-size: 2000x56
				min-size: 40x56
				text-style: 'm-info
				edge-color: (m/outline-variant)
				area-color: (m/surface-container-highest)
			]
			draw: [
				pen edge-color
				line-width 1
				fill-pen area-color
				box 0.5x0.5 (area-size + 1.5x1.5) 4
			]
		]
		info-area: info-area [
			facets: [
				spacer: 0x0
				text-style: 'm-info-area
			]
		]
		text-list-box: text-list-box [
			facets: [
				area-color: (m/surface-container-low)
				over-color: (material-look/layer m/surface-container-low m/on-surface material-look/hover)
				mark-color: (m/secondary-container)
				text-style: 'm-list-item
				row-high: 56
			]
			draw: [
				pen false
				fill-pen area-color
				box 0x0 (area-size + 2x2) 12
			]
			actors: [
				on-make: [
					append face/gob gob: make gob! [
						size: face/facets/size
						data: face
					]
					gob/draw: out: copy []
					face/facets/row-size: as-pair face/facets/size/x get-facet face 'row-high
					face/facets/skip-len: length? draw-list-cell 0x0 10x10 0.0.0 face-font? face ""
					do-style face 'on-update none
				]
			]
		]
		compact-list-box: text-list-box [
			facets: [
				max-size: 4000x3000
				text-style: 'm-compact-item
				row-high: 36
			]
		]
		code-list-box: text-list-box [
			facets: [
				max-size: 4000x3000
				text-style: 'm-code-line
				row-high: 22
				rich-list-items: true
				palette: (guie/controls/code-palette
					either look = 'material-dark [guie/controls/dark-code] [guie/controls/light-code]
					m/on-surface)
			]
			actors: [
				on-update: [guie/controls/draw-code face]
			]
		]
		tab-bar: tab-bar [
			facets: [
				size: 200x48
				min-size: 80x48
				max-size: 4000x48
				tab-gap: 16
				mark-high: 3
				edge-color: (m/outline-variant)
				mark-color: (m/primary)
				over-color: (material-look/faint m/on-surface material-look/hover)
				text-color: (m/on-surface-variant)
				chosen-color: (m/primary)
				text-style: 'm-tab
				chosen-style: 'm-tab
			]
		]
		drop-down: drop-down [
			facets: [
				size: 160x40
				min-size: 72x40
				max-size: 400x40
				valign: 'line
				area-color: (m/surface)
				content-color: (m/on-surface)
				edge-color: (m/outline)
				arrow-color: (m/on-surface-variant)
				text-style: 'm-drop-down
				text-room: 60
				menu-style: 'm-menu-item
				menu-color: (m/surface-container-high)
				menu-edge: (m/outline-variant)
				menu-over: (material-look/layer m/surface-container-high m/on-surface material-look/pressed)
				menu-chosen: (m/secondary-container)
				menu-corner: 4
				menu-pad: 8
				row-high: 40
			]
			draw: [
				pen edge-color
				line-width 1
				fill-pen area-fill
				box 0.5x0.5 (area-size + 1.5x1.5) 4
				translate (as-pair area-size/x - 18 area-size/y + 2 / 2)
				pen arrow-color
				line-width 2
				line-cap rounded
				line -5x-2.5 0x2.5 5x-2.5
				reset-matrix
			]
			actors: [
				on-draw: [
					do-style face 'on-say none
					face/facets/area-fill: material-look/filled face
						get-facet face 'area-color get-facet face 'content-color
					arg
				]
			]
		]
		switch: switch [
			facets: [
				size: 300x40
				max-size: 2000x40
				valign: 'line
				text-style: 'm-switch
				on-color: (m/primary)
				on-handle: (m/on-primary)
				off-color: (m/surface-container-highest)
				off-handle: (m/outline)
				edge-color: (m/outline)
			]
			faced: [
				track-pen: none
				handle-fill: none
				handle-round: 8
			]
			draw: [
				translate (as-pair 0 area-size/y + 2 - 32 / 2)
				pen track-pen
				line-width 2
				fill-pen track-fill
				box 1x1 51x31 15
				pen false
				fill-pen handle-fill
				circle handle-at handle-round
				reset-matrix
			]
			actors: [
				on-make: [
					unless select face/options 'size [
						set-facet face 'size as-pair 66 + first size-text-face face 2000x100 40
					]
				]
				on-draw: [
					either face/state/value [
						face/facets/track-pen: face/facets/track-fill: get-facet face 'on-color
						face/facets/handle-fill: get-facet face 'on-handle
						face/facets/handle-at: 36x16
						face/facets/handle-round: 12
					][
						face/facets/track-pen: get-facet face 'edge-color
						face/facets/track-fill: get-facet face 'off-color
						face/facets/handle-fill: get-facet face 'off-handle
						face/facets/handle-at: 16x16
						face/facets/handle-round: 8
					]
					arg
				]
			]
		]
		outline-button: button [
			facets: [
				edge-color: (m/outline)
				content-color: (m/primary)
				text-style: 'm-label-outlined
			]
			faced: [
				edge-pen: none
				layer-fill: none
			]
			draw: [
				pen edge-pen
				line-width 1
				fill-pen layer-fill
				box 0.5x0.5 (area-size + 1.5x1.5) (area-size/y + 2 / 2)
			]
			actors: [
				on-draw: [
					face/facets/edge-pen: get-facet face 'edge-color
					face/facets/layer-fill: either zero? material-look/state-amount face [false] [
						material-look/faint get-facet face 'content-color material-look/state-amount face
					]
					arg
				]
			]
		]
		status-text: status-text [
			facets: [
				size: 200x20
				max-size: 2000x20
				valign: 'line
				text-style: 'm-status
				tones: (compose either look = 'material-dark [
					[idle (m/outline) good 129.199.132 busy 255.183.77 bad (m/error)]
				][
					[idle (m/outline) good 46.125.50 busy 180.95.6 bad (m/error)]
				])
			]
		]
	]

	unless empty? guie/app-styles [guie/looks-of-styles/make-among styles copy/deep guie/app-styles]
	put guie/looks look styles
	]
]

guie/app-styles: copy []
