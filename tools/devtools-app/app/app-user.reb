Rebol [
    title: "What sees, uses and tests the windows of the app it is run in"
]

unless select system/options 'app-user [
    extend system/options 'app-user context [
        queue: copy []
        script: copy []
        original-awake: none
        began: none
        failure: none
        tests: copy []
        results: copy []
        seen: copy []
        said: ""
        running: none
        running-code: false
        newest-value: none
        usual-patience: 0:00:03
        patience-for-a-face: 0:00:01
        most-told-at-once: 10
        longest-reason: 300

        list-windows: does [
            any [all [gob? system/view/screen-gob system/view/screen-gob/pane] []]
        ]

        face-of: func [gob /local face] [
            face: gob/data
            all [object? face select face 'style same? gob select face 'gob face]
        ]

        whole: func [place [pair!]] [
            as-pair to integer! round place/x to integer! round place/y
        ]

        list-faces: func [
            "Each face in a gob: the face, its place in the window and its size"
            gob [gob!] at [pair!] found [block!] /local face
        ] [
            foreach sub any [gob/pane []] [
                if face: face-of sub [repend/only found [face at + sub/offset sub/size]]
                list-faces sub at + sub/offset found
            ]
            found
        ]

        text-typed: func ["The text of a face that takes typing, as the user sees it" face /local text] [
            text: get-facet face 'text-edit
            either all [text select face/facets 'hidden] [append/dup copy "" #"•" length? text] [text]
        ]

        words-of-face: func [face /local text] [
            text: any [text-typed face get-facet face 'text-body get-facet face 'text]
            if block? text [
                text: rejoin collect [foreach part text [if string? part [keep part]]]
            ]
            all [string? text trim copy text]
        ]

        text-of-row: func ["A row as text: one of source is a block of kinds and texts" row] [
            either block? row [
                rejoin collect [keep "" foreach part row [if string? part [keep part]]]
            ] [form row]
        ]

        rows-of-face: func ["The rows of a list, from the part of it that holds them" face /local rows] [
            rows: get-facet face 'contents
            all [
                block? rows
                select face/facets 'row-size
                collect [foreach row rows [keep text-of-row row]]
            ]
        ]

        tabs-of-face: func ["Where each tab of a tab bar starts and ends" face] [
            all [select face/facets 'texts select face/facets 'places]
        ]

        choices-of-face: func ["What a list, a tab bar or a drop-down offers" face /local texts] [
            texts: select face/facets 'texts
            any [
                rows-of-face face
                all [block? texts collect [foreach text texts [keep form text]]]
            ]
        ]

        open-menu: func ["The menu of the drop-down that is open, or none" /local controls] [
            all [
                value? 'guie
                controls: select guie 'controls
                controls/menu/face
                controls/menu
            ]
        ]

        value-of-face: func [face /local value] [
            all [
                not select face 'faces
                not get-facet face 'text-edit
                not error? set/any 'value try [get-face face]
                case [
                    percent? :value [round/to value 1%]
                    decimal? :value [round/to value 0.01]
                    any [logic? :value integer? :value string? :value] [:value]
                ]
            ]
        ]

        toggles: [check radio switch]

        holds-content: func ["Whether a face is the part of a list or an area that has its rows or its text" face] [
            true? any [face/style = 'text-box rows-of-face face]
        ]

        inner-of: func ["The part of a list or an area that holds its rows or its text" face /local found] [
            found: face
            foreach part any [select face 'faces []] [
                if holds-content part [found: part]
            ]
            found
        ]

        describe-face: func [face /local line part] [
            line: ajoin ["  " face/1]
            parse next face [any [
                'name set part word! (append line ajoin [" " part])
                | 'text set part string! (append line ajoin [" " mold part])
                | 'value set part string! (
                    append line ajoin [
                        case [
                            find toggles face/1 [", "]
                            find/match part "[" [" of "]
                            true [", at "]
                        ]
                        part
                    ]
                )
                | 'chosen set part string! (append line ajoin [", with " mold part " chosen"])
                | 'focused (append line ", which has the keys")
                | 'position set part pair! (append line ajoin ["  " part])
                | 'size set part pair! (append line ajoin [" " part])
            ]]
            line
        ]

        describe-window: func [window /local out faces] [
            out: ajoin ["Window " window/1 ", " mold window/2 ", " window/4 ":"]
            faces: last window
            if empty? faces [append out "^/  nothing with a name or words"]
            foreach face faces [append append out newline describe-face face]
            out
        ]

        describe-windows: does [describe-window-list second window-data none false]

        describe-window-list: func [windows] [
            if empty? windows [return "The app has no window open."]
            rejoin collect [
                foreach window windows [keep describe-window window keep "^/"]
                unless single? windows [keep "The last one is in front."]
            ]
        ]

        face-data: func [face at size /local inner words rows value name row toggle] [
            name: select face 'name
            toggle: find toggles face/style
            if all [not name any [face/style = 'scroller holds-content face]] [return none]
            inner: inner-of face
            rows: choices-of-face inner
            words: unless rows [words-of-face inner]
            value: value-of-face inner
            unless any [name words rows toggle not none? :value] [return none]
            row: reduce [face/style]
            if name [repend row ['name to word! name]]
            if words [repend row ['text words]]
            case [
                rows [
                    repend row ['value mold/flat new-line/all rows false]
                    if all [integer? :value pick rows value] [repend row ['chosen form pick rows value]]
                ]
                toggle [repend row ['value either true? select face/state 'value ["on"] ["off"]]]
                all [not none? :value not equal? :value words] [repend row ['value form value]]
            ]
            if same? face all [value? 'guie guie/focal-face] [append row 'focused]
            repend row ['position whole at 'size whole size]
        ]

        window-data: func [number picture? /local windows out index row faces detail] [
            windows: list-windows
            if all [number any [number < 1 number > length? windows]] [
                cause-error 'user 'message "No such window."
            ]
            out: copy []
            index: 0
            foreach window windows [
                index: index + 1
                row: reduce [index any [window/text ""] 'size whole window/size]
                if index = length? windows [append row 'front]
                faces: collect [
                    foreach each list-faces window 0x0 copy [] [
                        if detail: face-data each/1 each/2 each/3 [keep/only detail]
                    ]
                ]
                append/only row faces
                append/only out row
            ]
            out: reduce ['windows out]
            if all [picture? not empty? windows] [
                repend out ['picture encode 'png to-image pick windows any [number index]]
            ]
            out
        ]

        windows-with-text: func [number picture? text? /local answer] [
            answer: window-data number picture?
            if text? [repend answer ['text describe-window-list answer/2]]
            answer
        ]

        picture-of: func [number /local window] [
            window: either number [pick list-windows number] [last list-windows]
            all [window enbase encode 'png to-image window 64]
        ]

        find-face: func [
            "The window, the place in it and the size of what has a name or words"
            what [word! lit-word! string!] /local row
        ] [
            if all [string? what row: find-in-menu what] [return row]
            foreach window reverse copy list-windows [
                foreach each list-faces window 0x0 copy [] [
                    if any [
                        all [any-word? what (to word! what) = select each/1 'name]
                        all [string? what what = words-of-face each/1]
                    ] [return reduce [window each/2 each/3 each/1]]
                    if all [string? what row: find-tab each/1 what] [
                        return reduce [window each/2 + as-pair row/1 0 as-pair row/2 - row/1 each/3/y each/1]
                    ]
                    if all [string? what rows-of-face each/1 row: find rows-of-face each/1 what] [
                        return reduce [
                            window
                            each/2 + sub-gob-offset each/1 (index? row) - 1 * each/1/facets/row-size/y
                            each/1/facets/row-size
                            each/1
                        ]
                    ]
                ]
            ]
            none
        ]

        find-tab: func ["Where the tab with these words starts and ends" face what [string!] /local at] [
            all [
                tabs-of-face face
                at: find choices-of-face face what
                pick tabs-of-face face index? at
            ]
        ]

        find-in-menu: func ["The row of an open drop-down with these words" what [string!] /local menu at size] [
            all [
                menu: open-menu
                at: find choices-of-face menu/face what
                size: as-pair menu/gob/size/x menu/row-high
                reduce [menu/window (menu/row-middle index? at) - (size / 2) size menu/face]
            ]
        ]

        sub-gob-offset: func [face row-top /local rows] [
            rows: sub-gob? face
            (either rows [rows/offset] [0x0]) + as-pair 0 2 + row-top
        ]

        require-face: func [what] [
            any [find-face what do make error! rejoin ["there is no " mold what " in a window of the app"]]
        ]

        place-of: func [what [word! lit-word! string! pair!] /local found] [
            if pair? what [
                if empty? list-windows [do make error! "the app has no window open"]
                return reduce [last list-windows what]
            ]
            found: require-face what
            reduce [found/1 found/2 + (found/3 / 2)]
        ]

        later: func [step [block!]] [append/only queue step]

        actions-running: 0

        give: func [spec [block!] /local woken] [
            actions-running: actions-running + 1
            set/any 'woken try [wake-up gui-event-port make event! spec]
            actions-running: actions-running - 1
            if error? :woken [do :woken]
            if woken [append system/ports/system/data gui-event-port]
        ]

        names-event-port: func [ports [block! none!]] [
            foreach each any [ports []] [
                if all [port? each each/spec/scheme = 'event] [break/return true]
            ]
        ]

        waits-for-action: func [
            "Whether a step has to wait for the action that is running: it clicks or presses a key, and that action does not wait for the windows"
            step [block!] ports [block! none!]
        ] [
            all [actions-running > 0 find [point strike] step/1 not names-event-port ports]
        ]

        point: func [kind [word!] what /local place] [
            place: place-of what
            pointed-at: reduce [place/1 length? list-windows]
            give compose [type: (to lit-word! kind) window: (place/1) offset: (place/2)]
        ]

        pointed-at: [none 0]

        typed-in: func [
            "The window the keys go to: the one last pointed at, or the newest since."
        ] [
            either all [find list-windows pointed-at/1 pointed-at/2 = length? list-windows] [
                pointed-at/1
            ] [last list-windows]
        ]

        place-of-key: func ["Where a key's name is among those an event can have" key [word!]] [
            index? any [
                find system/catalog/event-keys key
                do make error! ajoin ["there is no key named " key]
            ]
        ]

        strike: func [key [char! word!] /local kinds pressed] [
            if empty? list-windows [do make error! "the app has no window open"]
            pressed: either word? key [
                reduce [quote code: place-of-key key]
            ] [reduce [quote key: key]]
            kinds: either char? key [[key key-up]] [[control control-up]]
            foreach kind kinds [
                unless empty? list-windows [
                    give compose [type: (to lit-word! kind) window: (typed-in) (pressed)]
                ]
            ]
        ]

        fail: func [why [string!] at] [
            failure: reduce [copy/part why longest-reason index? at describe-windows]
            clear queue
            script: copy []
        ]

        say-error: func [error [error!] /local text] [
            if error/type = 'throw [return join "it was left part-way by " error/id]
            text: system/catalog/errors/(error/type)/(error/id)
            if block? text [
                text: reform collect [
                    foreach part text [
                        keep/only either get-word? part [mold/flat get in error to word! part] [part]
                    ]
                ]
            ]
            either error/id = 'message [form error/arg1] [form any [text error/id]]
        ]

        run-code: func [
            "What code of a test gives. No other step is taken while it waits, and nothing in it leaves more than itself"
            code [block!] /local outcome
        ] [
            running-code: true
            set/any 'outcome try/all code
            running-code: false
            :outcome
        ]

        as-code-of-test: func [
            "This code as part of the text of the test, so an error in it is caught there and stops nothing"
            code [block!]
        ] [
            append copy/part script 0 code
        ]

        is-met?: func [condition [block!]] [
            set/any 'newest-value run-code condition
            all [not error? :newest-value not unset? :newest-value :newest-value]
        ]

        shorten: func [text [string!] most [integer!]] [
            either most < length? text [join copy/part text most "..."] [text]
        ]

        say-unmet: func [condition [block!]] [
            rejoin [
                "expected " shorten mold/flat condition 90
                case [
                    error? :newest-value [rejoin [", which failed: " shorten say-error newest-value 70]]
                    unset? :newest-value [", which gave nothing"]
                    true [rejoin [", which was " shorten mold/flat :newest-value 70]]
                ]
            ]
        ]

        await: func [condition [block!] patience [time!] deadline at times-run /local own-queue met] [
            deadline: any [deadline now/precise + patience]
            times-run: 1 + any [times-run 0]
            own-queue: queue
            met: is-met? condition
            case [
                not same? own-queue queue [true]
                met [true]
                now/precise > deadline [
                    fail rejoin [
                        say-unmet condition " after " to decimal! patience " seconds. Its code ran "
                        times-run either times-run = 1 [" time"] [" times"]
                        ": what is to be done once goes in a step before it"
                    ] at
                    true
                ]
                true [
                    insert/only queue reduce ['await condition patience deadline at times-run]
                    false
                ]
            ]
        ]

        await-face: func [step [block!] why [string!] /local deadline] [
            deadline: any [step/5 now/precise + patience-for-a-face]
            if now/precise > deadline [fail why step/4 return true]
            insert/only queue reduce [step/1 step/2 step/3 step/4 deadline]
            false
        ]

        do-queued: func [step [block!] /local outcome] [
            switch step/1 [
                await [return await step/2 step/3 step/4 step/5 step/6]
                point [
                    if error? outcome: try [place-of step/3] [return await-face step say-error outcome]
                    point step/2 step/3
                ]
                strike [
                    either empty? list-windows [fail "the app has no window open" step/3] [strike step/2]
                ]
            ]
            true
        ]

        do-script: func [/local outcome at after own-queue] [
            at: script
            own-queue: queue
            set/any 'outcome run-code as-code-of-test [do/next at 'after]
            if same? own-queue queue [
                either after [script: after] [fail say-error outcome at]
                foreach step queue [append/only step at]
            ]
        ]

        end-test: does [
            if running [
                append/only results reduce [
                    running
                    either failure [failure/1] [""]
                    either failure [failure/2] [0]
                    to integer! 1000 * to decimal! difference now/precise began
                ]
                append seen either failure [failure/3] [""]
                running: none
            ]
        ]

        begin-next-test: func [/local next-one] [
            next-one: take tests
            running: next-one/1
            script: next-one/2
            failure: none
            began: now/precise
        ]

        go-on: func ["Takes the steps that can be taken in a wait for these ports" ports [block! none!]] [
            unless running-code [forever [
                case [
                    all [not empty? queue waits-for-action first queue ports] [break]
                    not empty? queue [unless do-queued take queue [break]]
                    not tail? script [do-script]
                    running [end-test]
                    not empty? tests [begin-next-test]
                    true [break]
                ]
            ]]
        ]

        is-done?: does [
            all [empty? queue tail? script not running empty? tests]
        ]

        actions: context [
            click: func [
                "Presses and lets go on what has this name or these words, or at a place in the front window"
                'what [word! lit-word! string! pair!]
            ] [
                foreach kind [move down up] [later reduce ['point kind what]]
            ]
            drag: func [
                "Presses on the first, moves to the second and lets go there"
                'from [word! lit-word! string! pair!] 'onto [word! lit-word! string! pair!]
            ] [
                later reduce ['point 'move from]
                later reduce ['point 'down from]
                later reduce ['point 'move onto]
                later reduce ['point 'up onto]
            ]
            press: func [
                "Presses a key: a character, or a word such as enter, tab, backspace, escape, left or f1"
                key [char! word!]
            ] [
                if all [word? key not find [enter tab backspace escape] key] [place-of-key key]
                later reduce ['strike any [
                    all [word? key select [enter #"^M" tab #"^-" backspace #"^H" escape #"^["] key]
                    key
                ]]
            ]
            type: func [
                "Types text where the keys go"
                text [string!]
            ] [
                foreach letter text [press either letter = newline ['enter] [letter]]
            ]
            fill: func [
                "Clicks a field and types text in place of what it has"
                'what [word! lit-word! string! pair!] text [string!]
            ] [
                click :what
                press #"^A"
                press 'backspace
                type text
            ]
            face: func [
                "The face with this name or these words"
                'what [word! lit-word! string!]
            ] [
                pick require-face what 4
            ]
            value-of: func [
                "What a face holds: a field's text, a check's true or false"
                'what [word! lit-word! string!]
            ] [
                get-face pick require-face what 4
            ]
            sees: func [
                "Whether a window has a face with this name or these words, or words with these in them. A word no face has as its name stands for the words it holds"
                'what [word! lit-word! string!] /local held
            ] [
                to logic! any [
                    find-face what
                    all [word? what string? held: attempt [get what] what: held find-face what]
                    all [
                        string? what
                        foreach window list-windows [
                            foreach each list-faces window 0x0 copy [] [
                                if all [words-of-face each/1 find words-of-face each/1 what] [break/return true]
                            ]
                        ]
                    ]
                ]
            ]
            test: func [
                "One test: its name and the steps it takes"
                name [string!] steps [block!]
            ] [
                foreach each tests [
                    if name = first each [do make error! rejoin ["there are two tests named " mold name]]
                ]
                append/only tests reduce [name steps]
            ]
            expect: func [
                "Runs a condition again and again until it is true, and fails if it does not come true"
                condition [block!] /within "Wait longer or shorter than three seconds" patience [time! number!]
            ] [
                patience: case [
                    none? patience [usual-patience]
                    number? patience [to time! patience]
                    true [patience]
                ]
                later reduce ['await condition patience none]
            ]
        ]

        start: does [
            queue: copy []
            script: copy []
            tests: copy []
            results: copy []
            seen: copy []
            running: failure: none
            running-code: false
        ]

        take-steps: func [
            "Has these steps done as the app goes on"
            text [string!]
        ] [
            start
            script: bind load/all text actions
            running: "steps"
            began: now/precise
        ]

        take-tests: func [
            "Has the tests of a file done as the app goes on, or the one with this name"
            text [string!] only-named [string! none!] /local source
        ] [
            start
            source: load/all text
            if 'rebol = first source [source: skip source 2]
            do bind source actions
            if only-named [remove-each each tests [only-named <> first each]]
            collect [foreach each tests [keep first each]]
        ]

        news-after: func [
            "The results that came after this many, or none if there are no more yet"
            known [integer!]
        ] [
            if known < length? results [mold/flat copy/part skip results known most-told-at-once]
        ]

        say: func ["Keeps a text to be read in parts, and gives its length" text [string! none!]] [
            length? said: any [text ""]
        ]

        say-part: func [after [integer!] size [integer!]] [
            copy/part skip said after size
        ]
    ]
    system/options/app-user/original-awake: get in system/ports/system 'awake
    system/ports/system/awake: func [sport [port!] ports [block! none!] /only] bind [
        go-on ports
        either only [original-awake/only sport ports] [original-awake sport ports]
    ] system/options/app-user
]
