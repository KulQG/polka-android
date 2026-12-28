package ru.polkann.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.database.sqlite.SQLiteException;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

/** Shared wishlist actions for the catalogue, recommendations, and bookshelf. */
final class WishActions {
    private WishActions() {}

    static void bind(Activity activity, Button button, String title, String author, Runnable changed) {
        boolean read = BookStore.findRead(activity, title, author) != null;
        ReadingBook wish = read ? null : BookStore.findWish(activity, title, author);
        bind(activity, button, title, author, read, wish, changed);
    }

    static void bind(Activity activity, Button button, String title, String author,
                     boolean read, ReadingBook wish, Runnable changed) {
        if (read) {
            button.setVisibility(View.GONE);
            button.setOnClickListener(null);
            return;
        }

        button.setVisibility(View.VISIBLE);
        button.setAllCaps(false);
        button.setText(wish == null ? "Хочу прочитать" : "В списке ✓");
        button.setOnClickListener(view -> {
            Runnable refresh = () -> bind(activity, button, title, author, changed);
            if (wish == null) {
                try {
                    boolean added = BookStore.addWish(activity, title, author);
                    refresh.run();
                    if (added && changed != null) changed.run();
                } catch (SQLiteException exception) {
                    showFailure(activity);
                }
            } else {
                new AlertDialog.Builder(activity)
                        .setTitle("Убрать из списка «Хочу прочитать»?")
                        .setMessage(wish.title)
                        .setNegativeButton("Отмена", null)
                        .setPositiveButton("Убрать", (dialog, which) -> {
                            try {
                                boolean removed = BookStore.deleteWish(activity, wish.id);
                                refresh.run();
                                if (removed && changed != null) changed.run();
                            } catch (SQLiteException exception) {
                                showFailure(activity);
                            }
                        })
                        .show();
            }
        });
    }

    static void addManually(Activity activity, Runnable changed) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(24 * activity.getResources().getDisplayMetrics().density);
        form.setPadding(padding, 0, padding, 0);

        EditText title = field(activity, "Название книги", EditorInfo.IME_ACTION_NEXT);
        EditText author = field(activity, "Автор (необязательно)", EditorInfo.IME_ACTION_DONE);
        title.setNextFocusForwardId(author.getId());
        form.addView(title);
        form.addView(author);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Добавить в список «Хочу прочитать»")
                .setView(form)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Добавить", null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String enteredTitle = BookStore.trim(title.getText().toString());
            String enteredAuthor = BookStore.trim(author.getText().toString());
            if (enteredTitle.isEmpty()) {
                title.setError("Укажите название книги");
            } else {
                try {
                    if (BookStore.addWish(activity, enteredTitle, enteredAuthor)) {
                        dialog.dismiss();
                        if (changed != null) changed.run();
                        return;
                    }
                    boolean read = BookStore.findRead(activity, enteredTitle, enteredAuthor) != null;
                    title.setError(read ? "Книга уже есть в прочитанных" : "Книга уже есть в списке «Хочу прочитать»");
                } catch (SQLiteException exception) {
                    showFailure(activity);
                    return;
                }
            }
            title.requestFocus();
        });
        author.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
    }

    private static EditText field(Activity activity, String hint, int imeAction) {
        EditText input = new EditText(activity);
        input.setId(View.generateViewId());
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setHint(hint);
        AppTheme.styleField(input);
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        position.bottomMargin = Math.round(8 * density);
        input.setLayoutParams(position);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | imeAction);
        return input;
    }

    private static void showFailure(Activity activity) {
        Toast.makeText(activity, "Не удалось изменить список. Попробуйте ещё раз.", Toast.LENGTH_SHORT).show();
    }
}
