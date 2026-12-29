package com.likers.ams.notification;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.PasswordPolicy;
import com.likers.ams.security.AmsSecurityProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EmailTemplatesWelcomeTest {
    private static final String PASSWORD = "Te<m>p&\"'assphrase";

    private EmailTemplates templates(int minimumLength) {
        AmsSecurityProperties properties = new AmsSecurityProperties(
                new AmsSecurityProperties.Session(Duration.ofHours(8)),
                new AmsSecurityProperties.Login(5, Duration.ofMinutes(15)),
                new AmsSecurityProperties.Password(minimumLength),
                new AmsSecurityProperties.Cors(List.of("http://localhost:5173"))
        );
        return new EmailTemplates(
                "Asia/Kolkata",
                "https://ams.example.test/",
                new PasswordPolicy(properties)
        );
    }

    private EmployeeAccount account() {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(42L);
        account.setLoginId("<login&id>");
        account.setEmail("employee@example.test");
        account.setFirstName("Ada <script>");
        account.setLastName("O'Brien & Co");
        return account;
    }

    @Test
    void buildsWelcomeEmailWithRealPasswordRulesAndEscapesAllUserSuppliedHtml() {
        EmailMessage message = templates(14).welcome(account(), PASSWORD);

        assertThat(message.to()).isEqualTo("employee@example.test");
        assertThat(message.subject()).doesNotContain(PASSWORD);
        assertThat(message.textBody())
                .contains("Hello Ada <script> O'Brien & Co,")
                .contains("https://ams.example.test")
                .contains("Login ID: <login&id>")
                .contains("Temporary password: " + PASSWORD)
                .contains("1. Sign in to Likers AMS.")
                .contains("2. The system will ask you to set a new password.")
                .contains("3. Enter the temporary password above as your current password.")
                .contains("4. Choose a new password. Password rules: "
                        + "At least 14 characters and at most 72 UTF-8 bytes.")
                .contains("Do not share this password with anyone.")
                .contains("Delete this email after changing your password.")
                .contains("If sign-in fails, contact your administrator.");
        assertThat(message.htmlBody())
                .contains("Hello Ada &lt;script&gt; O&#39;Brien &amp; Co,")
                .contains("&lt;login&amp;id&gt;")
                .contains("Te&lt;m&gt;p&amp;&quot;&#39;assphrase")
                .contains("At least 14 characters and at most 72 UTF-8 bytes.")
                .contains("href=\"https://ams.example.test\"")
                .doesNotContain("<script>")
                .doesNotContain("<login&id>");
        assertThat(message.toString()).doesNotContain(PASSWORD);
    }

    @Test
    void readsTheConfiguredMinimumLengthInsteadOfHardCodingIt() {
        EmailMessage message = templates(20).welcome(account(), PASSWORD);

        assertThat(message.textBody())
                .contains("Password rules: At least 20 characters and at most 72 UTF-8 bytes.");
        assertThat(message.htmlBody())
                .contains("Password rules: At least 20 characters and at most 72 UTF-8 bytes.");
    }
}
