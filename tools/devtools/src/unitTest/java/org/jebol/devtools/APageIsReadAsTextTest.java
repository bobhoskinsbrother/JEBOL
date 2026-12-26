package org.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class APageIsReadAsTextTest {

    @Test
    @DisplayName("a page's headings, paragraphs, links and marks are written as Markdown, and what is round its main part is left out")
    void readsProse() {
        assertThat(PageText.read("""
                <head><title>Not this</title></head>
                <main>

                <h1>Access</h1>

                <p>Use <code>secure</code>, as in
                <a href="../start/security.html#net">Security</a>: it is <strong>on</strong> &amp; stays.</p>

                <h2 id="x">More</h2>
                <ul>
                <li>one <code>&lt;b&gt;</code></li>
                <li>two</li>
                </ul>
                </main>
                <script src="x.js"></script>""")).isEqualTo("""
                # Access

                Use `secure`, as in [Security](../start/security.html#net): it is **on** & stays.

                ## More

                - one `<b>`
                - two""");
    }

    @Test
    @DisplayName("code keeps its lines and spaces, with its language named")
    void readsCode() {
        assertThat(PageText.read("""
                <main><pre class="language-rebol" data-run="main">if 2 &gt; 1 [
                    print "yes"
                ]</pre></main>""")).isEqualTo("""
                ```rebol
                if 2 > 1 [
                    print "yes"
                ]
                ```""");
    }

    @Test
    @DisplayName("a table is written with its columns, and a tab under the name of its platform")
    void readsTablesAndTabs() {
        assertThat(PageText.read("""
                <main><table>
                <tr><th>Tool</th><th>Does</th></tr>
                <tr><td><code>word</code></td><td>help</td></tr>
                </table>
                <div class="tabs">
                <div data-tab="Linux">
                <p>Here.</p>
                </div>
                </div></main>""")).isEqualTo("""
                | Tool | Does |
                | --- | --- |
                | `word` | help |

                **Linux**

                Here.""");
    }
}
