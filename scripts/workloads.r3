Rebol [Title: "Time one kind of work at a time"]

fib: func [n] [either n < 2 [n] [(fib n - 1) + (fib n - 2)]]
one: func [x] [x]
box: context [a: 1]

count-global: func [] [counter: 0 loop 1000000 [counter: counter + 1] counter]
count-local: func [/local i] [i: 0 loop 1000000 [i: i + 1] i]
calls: func [] [loop 1000000 [one 1]]
recursion: func [] [fib 24]
lookup: func [/local x] [loop 1000000 [x: box/a] x]
series: func [/local b] [b: copy [] repeat i 1000000 [append b i] b]
strings: func [/local s] [s: copy "" repeat i 1000000 [append s "x"] s]

measure: func [job /local start elapsed result] [
    start: stats/timer
    result: do job
    elapsed: stats/timer - start
    result: mold result
    print [job to integer! elapsed / 0:00:00.000001 length? result checksum to binary! result 'sha256]
]

loop any [all [value? 'rounds rounds] 10] [
    foreach job [count-global count-local calls recursion lookup series strings] [measure job]
]
