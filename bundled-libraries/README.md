# Built-in Maven libraries

`libraries.txt` lists what is built in, `index.txt` is the generated list of files with their SHA-256 checksums, and
`files/` holds the files themselves (not committed; they are third-party jars from Maven Central).

To fill `files/` and rewrite `index.txt`, take `META-INF/libraries.list` out of a CookiePaper jar and run, with the
`libraries` folder of a CookiePaper server on the class path:

    java -cp "<all jars under libraries/>" scripts/ResolveLibraries.java bundled-libraries libraries.list
