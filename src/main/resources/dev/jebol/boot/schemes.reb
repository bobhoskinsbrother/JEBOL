sys/init-schemes

sys/make-scheme [title: {Modules bundled with this build} name: 'bundled]

sys/make-scheme [title: {Notifications} name: 'notification awake: func [event] [true]]

sys/make-scheme [title: {Location} name: 'location awake: func [event] [true]
    spec: make system/standard/port-spec-head [timeout: 30]
]

sys/make-scheme [title: {Camera} name: 'camera awake: func [event] [true]
    spec: make system/standard/port-spec-head [timeout: 30 size: none rate: none]
]
