wrong: 0
recycle
port: open crypt://AES-256-ECB
loop 40 [
    modify port 'direction 'encrypt
    modify port 'key #{000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F}
    if #{8EA2B7CA516745BFEAFC49904B496089} <> try [
        read write port #{00112233445566778899AABBCCDDEEFF}
    ] [wrong: wrong + 1]
]
print ["wrong answers:" wrong]
