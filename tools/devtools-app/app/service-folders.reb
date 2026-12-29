Rebol [title: "Choosing a folder on the service machine"]

service-folders: make object! [
    path: %/
    rows: copy []
    for-new?: false
]

list-service-folders: closure [/local folder dialog] [
    folder: dirize to-rebol-file get-face in-dialog 'server-folder
    dialog: workbench/dialog
    send-request/then reduce ['list-dir folder] func [answer] [
        if same? dialog workbench/dialog [show-service-folders folder first answer]
    ]
]

show-service-folders: func [folder rows] [
    service-folders/path: folder
    service-folders/rows: collect [
        foreach row rows [if dir? row/1 [keep/only row]]
    ]
    set-face/list in-dialog 'server-folders reduce [
        'list collect [
            foreach row service-folders/rows [keep either row/3 [row/3] [form row/1]]
        ]
        'value none
    ]
]

choose-server-folder: func [row [integer! none!]] [
    if row [
        set-face in-dialog 'server-folder form join service-folders/path service-folders/rows/:row/1
    ]
]

use-server-folder: func [/local folder] [
    folder: dirize to-rebol-file get-face in-dialog 'server-folder
    either service-folders/for-new? [
        set-face face-of 'new-place form folder
        close-dialog
    ] [open-app folder]
]

browse-service-folders: func [/for-new /local action heading] [
    if workbench/dialog [exit]
    if owner-link/lost? [tell-status "Connect to a service first." exit]
    service-folders/for-new?: true? for-new
    action: either for-new ["Choose folder"] ["Open"]
    heading: either for-new ["Choose the new app's folder"] ["Open an app"]
    workbench/dialog: view/no-wait/options compose/deep [
        group 1 [
            label "Folder on the service machine"
            group [
                server-folder: field options [size: 420x38] do [list-service-folders]
                button "List folders" do [list-service-folders]
            ]
            server-folders: file-list do [choose-server-folder value]
            group [
                use-folder: button (action) do [use-server-folder]
                toggle "Cancel" do [close-dialog]
            ]
        ]
    ] compose [title: (heading)]
    set-face in-dialog 'server-folder form any [workbench/folder %/]
    list-service-folders
]
