package com.cuzdan.notification.mail;

import com.cuzdan.notification.client.AuthUserClient;
import com.cuzdan.notification.client.UserContact;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * E-posta gönderimi (6.11, plan §5.1 S4). Uygulama içi bildirimle aynı işlemde üretilen {@link OutgoingEmail}
 * olayını <b>commit'ten sonra</b> ve <b>ayrı bir thread'de</b> işler:
 * <ul>
 *   <li>Commit sonrası: işlem geri alınırsa (hata, yeniden deneme) e-posta hiç gitmez; olay yeniden teslim edilip
 *       tekrar işlense de idempotency yüzünden ikinci kez commit olmaz, e-posta da bir kez gider.</li>
 *   <li>Asenkron: SMTP ve S4 gecikmesi RabbitMQ tüketicisini bekletmez.</li>
 *   <li>Hata yutulur: auth-service ya da SMTP sunucusu yanıt vermezse e-posta atlanır ve loglanır; uygulama içi
 *       bildirim zaten kaydedilmiştir (plan: "E-posta atlanır, uygulama içi bildirim yine oluşur"). Yani e-posta
 *       "en fazla bir kez" gider; kaybolabilir ama asla iki kez gitmez.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty(name = "cuzdan.mail.enabled")
public class EmailNotifier {

    private final JavaMailSender mailSender;
    private final AuthUserClient authUserClient;
    private final MailProperties props;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void send(OutgoingEmail email) {
        try {
            String to;
            String text;
            if (email.address() != null) {
                to = email.address();
                text = email.body() + "\n\n— Cüzdan Takip\n" + props.appUrl();
            } else {
                UserContact contact = authUserClient.findContact(email.userId());
                if (contact == null || contact.email() == null || contact.email().isBlank()) {
                    log.warn("E-posta atlandı, adres yok: userId={}", email.userId());
                    return;
                }
                to = contact.email();
                text = userText(contact.firstName(), email.body());
            }
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(props.from());
            message.setTo(to);
            message.setSubject(email.subject());
            message.setText(text);
            mailSender.send(message);
            log.info("E-posta gönderildi: userId={} konu=\"{}\"", email.userId(), email.subject());
        } catch (RuntimeException ex) { // MailException ve Feign istisnaları RuntimeException
            // S4 hatası (Feign) ya da SMTP hatası: uygulama içi bildirim zaten var, e-posta atlanır
            log.warn("E-posta gönderilemedi, atlandı: userId={} konu=\"{}\": {}", email.userId(), email.subject(),
                    ex.getMessage());
        }
    }

    private String userText(String firstName, String body) {
        String greeting = firstName == null || firstName.isBlank() ? "Merhaba," : "Merhaba " + firstName.strip() + ",";
        return greeting + "\n\n" + body
                + "\n\nTüm bildirimlerin: " + props.appUrl() + "/notifications"
                + "\n\nBu e-postayı bildirim tercihlerinde e-posta seçeneği açık olduğu için aldın. "
                + "Profil > Bildirim tercihleri sayfasından kapatabilirsin."
                + "\n— Cüzdan Takip";
    }
}
