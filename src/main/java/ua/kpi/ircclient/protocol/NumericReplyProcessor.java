package ua.kpi.ircclient.protocol;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import ua.kpi.ircclient.service.IrcClientService;

import java.util.List;

public class NumericReplyProcessor extends IrcMessageProcessor {

    public NumericReplyProcessor(IrcClientService service) {
        super(service);
    }

    @Override
    protected boolean canProcess(IrcMessage message) {
        return message.isNumeric();
    }

    @Override
    protected void fillDetails(IrcMessage message) {
        List<String> params = message.getParams();
        message.setSender(message.getPrefix());
        message.setTarget(message.getParam(0));
        String serverText = params.size() > 1
                ? String.join(" ", params.subList(1, params.size()))
                : "";
        message.setText(message.isError() ? describeError(message, serverText) : serverText);
    }

    private String describeError(IrcMessage message, String serverText) {
        String a = message.getParam(1);
        String b = message.getParam(2);
        return switch (message.getCode()) {
            case 401 -> tr("Користувача або каналу «{0}» не існує", a);
            case 402 -> tr("Сервер «{0}» не знайдено", a);
            case 403 -> tr("Канал «{0}» не існує", a);
            case 404 -> tr("Не вдалося надіслати повідомлення в {0}: немає прав або ви не перебуваєте в каналі", a);
            case 405 -> tr("Забагато відкритих каналів, неможливо приєднатися до {0}", a);
            case 406 -> tr("Нікнейм «{0}» не знайдено", a);
            case 411 -> tr("Не вказано отримувача повідомлення");
            case 412 -> tr("Порожнє повідомлення не надіслано");
            case 421 -> tr("Сервер не підтримує команду {0}", a);
            case 431 -> tr("Не вказано нікнейм");
            case 432 -> tr("Некоректний нікнейм «{0}»", a);
            case 433 -> tr("Нікнейм «{0}» вже зайнятий", a);
            case 436, 437 -> tr("Нікнейм «{0}» тимчасово недоступний", a);
            case 441 -> tr("{0} не перебуває в каналі {1}", a, b);
            case 442 -> tr("Ви не перебуваєте в каналі {0}", a);
            case 443 -> tr("{0} вже перебуває в каналі {1}", a, b);
            case 451 -> tr("Ви ще не зареєстровані на сервері");
            case 461 -> tr("Недостатньо параметрів для команди {0}", a);
            case 462 -> tr("Ви вже зареєстровані на сервері");
            case 464 -> tr("Невірний пароль сервера");
            case 465 -> tr("Вас заблоковано на цьому сервері");
            case 467 -> tr("Для каналу {0} вже встановлено пароль", a);
            case 471 -> tr("Канал {0} заповнений (+l)", a);
            case 472 -> tr("Невідомий режим «{0}»", a);
            case 473 -> tr("Канал {0} доступний лише за запрошенням (+i)", a);
            case 474 -> tr("Вас заблоковано в каналі {0} (+b)", a);
            case 475 -> tr("Невірний пароль каналу {0} (+k)", a);
            case 476 -> tr("Некоректна назва каналу «{0}»", a);
            case 477 -> tr("Канал {0} вимагає зареєстрований нікнейм", a);
            case 478 -> tr("Список банів каналу {0} заповнений", a);
            case 481 -> tr("Недостатньо прав IRC-оператора");
            case 482 -> tr("Недостатньо прав: ви не оператор каналу {0}", a);
            case 501 -> tr("Невідомий режим користувача");
            case 502 -> tr("Не можна змінювати режими інших користувачів");
            case 902 -> tr("Нікнейм заблоковано. Увійдіть в обліковий запис іншим способом");
            case 904 -> tr("Помилка автентифікації SASL: невірний нікнейм або пароль");
            case 905 -> tr("Помилка SASL: повідомлення автентифікації задовге");
            case 906 -> tr("Автентифікацію SASL перервано");
            case 907 -> tr("Ви вже автентифіковані");
            case 908 -> tr("Сервер не підтримує цей механізм SASL");
            default -> serverText;
        };
    }
}
