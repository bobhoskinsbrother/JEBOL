Rebol [title: "The dev tools' local service"]

secure (compose/deep [file [allow read] (system/options/data) allow])

do %service.reb
commands/tools: find-tools all [system/options/args/1 to-rebol-file system/options/args/1]
result: service-socket/start
if string? result [print result quit/return 1]
service-socket/serve
