Rebol [title: "The workbench's Build with AI page"]

most-work: 500
first-ai-request: "Run my app and tell me what it does."

ability-boxes: [let-run let-debug let-code let-use let-test let-package]
ability-words: ["run" "debug" "code" "use" "test" "package"]

mcp-settings-for-jar: {{
  "mcpServers": {
    "jebol": {
      "command": "java",
      "args": ["-jar", JAR, "mcp"]
    }
  }
}}

lay-out-build-with-ai: does [
    compose/deep [
        panel 1 [
            ai-setup: group 1 [
                ai-off: group 1 [
                    text "An LLM can run, test and change this app while you watch." options [size: 420x20]
                    allow-ai: button "Allow AI" do [
                        set-face face-of 'let-llm true
                        choose-for-llm
                    ]
                ]
                ai-on: group 1 [
                    let-llm: switch "Allow AI" do [choose-for-llm]
                    text "1. On the service machine, open Claude Code in"
                    ai-folder: text "" options [size: 420x20]
                    text "2. Add these MCP settings, then reconnect Claude Code."
                    mcp-settings: settings-list
                    copy-settings: button "Copy MCP settings" do [copy-workbench-text make-mcp-settings]
                    text (ajoin [{3. Ask it: "} first-ai-request {"}])
                    copy-first-request: outline-button "Copy first request" do [
                        copy-workbench-text first-ai-request
                    ]
                ]
            ]
            show-abilities: outline-button "What AI can do" do [fold-abilities]
            abilities-card: group 1 [
                abilities: group 3 [
                    let-run: check "Run it" on do [choose-for-llm-if-on]
                    let-debug: check "Debug it" on do [choose-for-llm-if-on]
                    let-code: check "Run code" on do [choose-for-llm-if-on]
                    let-use: check "Use it" on do [choose-for-llm-if-on]
                    let-test: check "Test it" on do [choose-for-llm-if-on]
                    let-package: check "Package" on do [choose-for-llm-if-on]
                ]
            ]
        ]
        activity-card: panel 1 [
            activity-title: title "Activity"
            view-changes: outline-button "View changes" do [show-changes]
            llm-work: work-list
        ]
    ]
]

make-mcp-settings: func [/local jar] [
    jar: either workbench/tools [to-local-file workbench/tools] ["/path/to/jebol-devtools.jar"]
    replace/case copy mcp-settings-for-jar "JAR" encode 'json jar
]

show-ai-setup: does [
    set-face face-of 'ai-folder to-local-file any [workbench/folder %""]
    show-list 'mcp-settings colour-source make-mcp-settings
    show-only 'ai-setup either workbench/ai-enabled? [[ai-on]] [[ai-off]]
]

fold-abilities: does [
    show-only 'abilities-card either empty? select face-of 'abilities-card 'faces [[abilities]] [[]]
]

list-abilities: has [at] [
    collect [
        repeat at length? ability-boxes [
            if is-chosen ability-boxes/:at [keep ability-words/:at]
        ]
    ]
]

choose-for-llm: func [/local request] [
    request: either is-chosen 'let-llm [
        reduce ['allow-llm collect [foreach ability list-abilities [keep to word! ability]]]
    ] [copy [block-llm]]
    unless send-request request [show-ai-permissions workbench/ai-enabled? workbench/ai-abilities]
]

choose-for-llm-if-on: does [
    if is-chosen 'let-llm [choose-for-llm]
]

show-ai-permissions: func [enabled? [logic!] allowed [block!] /local names at] [
    names: collect [foreach ability allowed [keep form ability]]
    set-face face-of 'let-llm enabled?
    repeat at length? ability-boxes [
        set-face face-of ability-boxes/:at true? find names ability-words/:at
    ]
    workbench/ai-enabled?: enabled?
    workbench/ai-abilities: copy allowed
    show-ai-setup
]

add-ai-work: func [text [string!] /local at] [
    at: 1 + length? workbench/ai-work
    foreach line split trim/tail copy text newline [append workbench/ai-work detab line]
    show-ai-work-from at
]

show-ai-work: does [show-ai-work-from 1]

show-ai-work-from: func [at [integer!] /local box gone] [
    if empty? workbench/ai-work [
        clear workbench/ai-rows
        show-list 'llm-work ["AI activity will appear here."]
        exit
    ]
    box: first select face-of 'llm-work 'faces
    wrap-from workbench/ai-rows workbench/ai-work at :wrap-activity to integer! box/gob/size/x - 40
    gone: drop-oldest workbench/ai-work workbench/ai-rows most-work
    show-list-in-place/follow/dropped 'llm-work join-rows workbench/ai-rows gone
]

wrap-activity: func [line [string!] width [integer!]] [
    wrap-words first select face-of 'llm-work 'faces line width
]
