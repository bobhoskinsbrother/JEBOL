Rebol []
show: func [label code /local r][
    r: try code
    print [reduce label "|" either error? :r [mold reduce [r/type r/id r/arg1 r/arg2]] [copy/part mold/flat :r 200]]
]
key: #{000102030405060708090A0B0C0D0E0F}
iv: #{101112131415161718191A1B}
m20: #{000102030405060708090A0B0C0D0E0F10111213}
fresh: func [c][make port! compose [scheme: 'crypt algorithm: (to lit-word! c) key: (key) init-vector: (iv)]]
cs: [aes-128-ecb aes-128-cbc aes-128-gcm aes-128-ccm chacha20 chacha20-poly1305 des_ecb camellia-128-cbc]
foreach c cs [
    if find system/catalog/ciphers c [
        show ["read after key change" c] [p: open fresh c modify p 'tag-length 8 write p m20 modify p 'key key reduce [read p read p]]
        show ["take after key change" c] [p: open fresh c modify p 'tag-length 8 write p m20 modify p 'key key take p]
        show ["write after key change unread" c] [p: open fresh c modify p 'tag-length 8 write p m20 modify p 'key key write p m20 read p]
        show ["update twice" c] [p: open fresh c modify p 'tag-length 8 write p m20 reduce [take p take p]]
        show ["update first" c] [p: open fresh c modify p 'tag-length 8 update p read p]
        show ["direction change" c] [p: open fresh c modify p 'tag-length 8 write p m20 modify p 'direction 'decrypt read p]
        foreach d [aes-128-ecb aes-128-gcm chacha20][
            if find system/catalog/ciphers d [
                show ["read after algorithm" c d] [p: open fresh c modify p 'tag-length 8 write p m20 modify p 'algorithm d read p]
                show ["write after algorithm" c d] [p: open fresh c modify p 'tag-length 8 write p m20 modify p 'algorithm d write p m20 read p]
            ]
        ]
        show ["same algorithm" c] [p: open fresh c modify p 'tag-length 8 write p m20 modify p 'algorithm c reduce [read p (write p m20 take p)]]
    ]
]
