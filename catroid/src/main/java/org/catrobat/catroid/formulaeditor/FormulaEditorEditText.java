package org.catrobat.catroid.formulaeditor;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.Layout;
import android.text.Spannable;
import android.util.AttributeSet;
import android.util.Log;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.View.OnTouchListener;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.PopupWindow;

import androidx.core.content.ContextCompat;

import com.danvexteam.lunoscript_annotations.LunoClass;

import org.catrobat.catroid.R;
import org.catrobat.catroid.content.bricks.Brick;
import org.catrobat.catroid.formulaeditor.InternFormula.TokenSelectionType;
import org.catrobat.catroid.ui.fragment.FormulaEditorFragment;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@SuppressLint("AppCompatCustomView")
@LunoClass
public class FormulaEditorEditText extends EditText implements OnTouchListener {

    private static final String TAG = "FormulaEditorEditText";

    private FormulaEditorHistory history = null;
    FormulaEditorFragment formulaEditorFragment = null;
    private int absoluteCursorPosition = 0;
    private InternFormula internFormula;
    private final Context context;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint selectionFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectionStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF currentPillRect = new RectF();
    private final RectF startPillRect = new RectF();
    private final RectF targetPillRect = new RectF();
    private final RectF lineTempRect = new RectF();
    private float selectionAlpha = 0f;
    private float startSelectionAlpha = 0f;
    private float targetSelectionAlpha = 0f;
    private int selStartIndex = -1;
    private int selEndIndex = -1;
    private TokenSelectionType currentSelectionType = TokenSelectionType.USER_SELECTION;
    private ValueAnimator selectionAnimator;
    private final PathInterpolator selectionEase = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);

    private final Set<Integer> foldedBracketOccurrences = new HashSet<>();

    private PopupWindow foldButtonPopup = null;
    private Button foldButton = null;

    final GestureDetector gestureDetector;

    public FormulaEditorEditText(Context context) {
        super(context);
        this.context = context;
        this.gestureDetector = createGestureDetector(context);
    }

    public FormulaEditorEditText(Context context, AttributeSet attrs) {
        super(context, attrs);
        this.context = context;
        this.gestureDetector = createGestureDetector(context);
    }

    private GestureDetector createGestureDetector(Context ctx) {
        return new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent event) {
                internFormula.setCursorAndSelection(absoluteCursorPosition, true);
                history.updateCurrentSelection(internFormula.getSelection());
                highlightSelection();
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent motion) {
                Layout layout = getLayout();
                if (layout != null) {
                    int x = (int) motion.getX() - getPaddingLeft() + getScrollX();
                    int y = (int) motion.getY() - getPaddingTop() + getScrollY();

                    if (y < 0) y = 0;
                    if (y >= layout.getHeight()) y = Math.max(0, layout.getHeight() - 1);

                    int line = layout.getLineForVertical(y);
                    int tempCursorPosition = layout.getOffsetForHorizontal(line, x);

                    if (tempCursorPosition < 0) tempCursorPosition = 0;
                    if (tempCursorPosition > length()) tempCursorPosition = length();

                    if (!isDoNotMoveCursorOnTab()) {
                        absoluteCursorPosition = tempCursorPosition;
                    }
                    absoluteCursorPosition = Math.min(absoluteCursorPosition, length());
                    setSelection(absoluteCursorPosition);
                    postInvalidate();

                    internFormula.setCursorAndSelection(absoluteCursorPosition, false);

                    highlightSelection();
                    history.updateCurrentSelection(internFormula.getSelection());
                    history.updateCurrentCursor(absoluteCursorPosition);

                    formulaEditorFragment.refreshFormulaPreviewString(internFormula.getExternFormulaString());
                    formulaEditorFragment.updateButtonsOnKeyboardAndInvalidateOptionsMenu();
                }
                return true;
            }
        });
    }

    public void addTokensToActiveFormula(List<InternToken> tokensToAdd) {
        if (internFormula == null || tokensToAdd == null || tokensToAdd.isEmpty()) {
            Log.w(TAG, "addTokensToActiveFormula: internFormula is null or tokensToAdd is null/empty");
            return;
        }

        internFormula.insertTokens(context, tokensToAdd);

        pushToHistoryAndRefreshPreviewString();
        if (formulaEditorFragment != null) {
            formulaEditorFragment.updateButtonsOnKeyboardAndInvalidateOptionsMenu();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    public void init(FormulaEditorFragment formulaEditorFragment) {
        this.formulaEditorFragment = formulaEditorFragment;
        this.setOnTouchListener(this);
        this.setLongClickable(false);
        this.setSelectAllOnFocus(false);
        this.setCursorVisible(false);

        setTextColor(ContextCompat.getColor(context, R.color.nc_text_primary));
        setHintTextColor(ContextCompat.getColor(context, R.color.nc_text_secondary));

        float density = context.getResources().getDisplayMetrics().density;
        if (getBackground() != null) {
            GradientDrawable backgroundDrawable = new GradientDrawable();
            backgroundDrawable.setColor(ContextCompat.getColor(context, R.color.nc_surface_field));
            backgroundDrawable.setCornerRadius(18f * density);
            backgroundDrawable.setStroke(
                    Math.max(1, (int) (1f * density)),
                    ContextCompat.getColor(context, R.color.nc_outline)
            );
            setBackground(backgroundDrawable);
            int padH = (int) (16f * density);
            int padV = (int) (14f * density);
            setPadding(padH, padV, padH, padV);
        }

        selectionFillPaint.setStyle(Paint.Style.FILL);
        selectionStrokePaint.setStyle(Paint.Style.STROKE);
        selectionStrokePaint.setStrokeWidth(1.5f * density);

        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(2.5f * density);

        removeCallbacks(cursorAnimation);
        cursorAnimation.run();
    }

    public List<InternToken> getSelectedTokens() {
        return internFormula.getSelectedTokenForCopy();
    }

    private void pushToHistoryAndRefreshPreviewString() {
        history.push(new UndoState(internFormula.getInternFormulaState(),
                formulaEditorFragment.getCurrentBrickField()));
        String resultingText = updateTextAndCursorFromInternFormula();
        setSelection(absoluteCursorPosition);
        formulaEditorFragment.refreshFormulaPreviewString(resultingText);
    }

    public void addTokens(List<InternToken> tokens) {
        internFormula.addTokens(context, tokens);
        pushToHistoryAndRefreshPreviewString();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed && selStartIndex >= 0 && selEndIndex > selStartIndex) {
            computeSingleLineBounds(selStartIndex, selEndIndex, currentPillRect);
            targetPillRect.set(currentPillRect);
        }
    }

    public void enterNewFormula(UndoState state) {
        foldedBracketOccurrences.clear();
        hideFoldPopup();

        internFormula = state.internFormulaState.createInternFormulaFromState();
        internFormula.generateExternFormulaStringAndInternExternMapping(context);

        updateTextAndCursorFromInternFormula();

        internFormula.selectWholeFormula();
        highlightSelection();

        if (history == null) {
            history = new FormulaEditorHistory(state);
        } else {
            history.updateCurrentState(state);
        }
    }

    public void updateVariableReferences(String oldName, String newName) {
        if (internFormula == null) {
            return;
        }
        internFormula.updateVariableReferences(oldName, newName, this.context);
        history.push(new UndoState(internFormula.getInternFormulaState(),
                formulaEditorFragment.getCurrentBrickField()));
        Map<Brick.FormulaField, InternFormulaState> initialState = history.initialStates;
        for (Map.Entry<Brick.FormulaField, InternFormulaState> state : initialState.entrySet()) {
            state.getValue().updateUserDataTokens(InternTokenType.USER_VARIABLE, oldName, newName);
        }
        String resultingText = updateTextAndCursorFromInternFormula();
        setSelection(absoluteCursorPosition);
        formulaEditorFragment.refreshFormulaPreviewString(resultingText);
    }

    public void updateListReferences(String oldName, String newName) {
        if (internFormula == null) {
            return;
        }
        internFormula.updateListReferences(oldName, newName, this.context);
        history.push(new UndoState(internFormula.getInternFormulaState(),
                formulaEditorFragment.getCurrentBrickField()));
        Map<Brick.FormulaField, InternFormulaState> initialState = history.initialStates;
        for (Map.Entry<Brick.FormulaField, InternFormulaState> state : initialState.entrySet()) {
            state.getValue().updateUserDataTokens(InternTokenType.USER_LIST, oldName, newName);
        }
        String resultingText = updateTextAndCursorFromInternFormula();
        setSelection(absoluteCursorPosition);
        formulaEditorFragment.refreshFormulaPreviewString(resultingText);
    }

    private boolean cursorOn = true;
    private final Runnable cursorAnimation = new Runnable() {
        @Override
        public void run() {
            cursorOn = !cursorOn;
            int accent = ContextCompat.getColor(context, R.color.nc_accent);
            paint.setColor(cursorOn ? accent : Color.TRANSPARENT);
            invalidate();
            postDelayed(cursorAnimation, 500);
        }
    };

    public void syncCursorPosition() {
        absoluteCursorPosition = getSelectionStart();
        absoluteCursorPosition = Math.min(absoluteCursorPosition, length());

        if (internFormula != null) {
            internFormula.setCursorAndSelection(absoluteCursorPosition, false);
        }

        highlightSelection();

        if (history != null && internFormula != null) {
            history.updateCurrentSelection(internFormula.getSelection());
            history.updateCurrentCursor(absoluteCursorPosition);
        }

        if (formulaEditorFragment != null && internFormula != null) {
            formulaEditorFragment.refreshFormulaPreviewString(internFormula.getExternFormulaString());
            formulaEditorFragment.updateButtonsOnKeyboardAndInvalidateOptionsMenu();
        }

        postInvalidate();
        checkForBracketNearCursor();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        drawRoundedSelection(canvas);
        super.onDraw(canvas);
        absoluteCursorPosition = Math.min(Math.max(0, absoluteCursorPosition), length());

        Layout layout = getLayout();
        if (layout != null && length() > 0 && absoluteCursorPosition <= length()) {
            int line = layout.getLineForOffset(absoluteCursorPosition);
            float xCoordinate = layout.getPrimaryHorizontal(absoluteCursorPosition) + getPaddingLeft();
            float startYCoordinate = layout.getLineBaseline(line) + layout.getLineAscent(line) + getPaddingTop();
            float endYCoordinate = layout.getLineBaseline(line) + layout.getLineAscent(line) + getTextSize() + getPaddingTop();
            endYCoordinate += line == 0 ? 5 : 0;

            canvas.drawLine(xCoordinate, startYCoordinate, xCoordinate, endYCoordinate, paint);
        }
    }

    private void drawRoundedSelection(Canvas canvas) {
        if (selectionAlpha <= 0.01f || selStartIndex < 0 || selEndIndex <= selStartIndex) return;
        Layout layout = getLayout();
        if (layout == null || selEndIndex > length()) return;

        float density = context.getResources().getDisplayMetrics().density;
        float corner = 10f * density;
        boolean isError = currentSelectionType != TokenSelectionType.USER_SELECTION;

        int fillColor = ContextCompat.getColor(context, isError ? R.color.nc_danger_container : R.color.nc_accent_container);
        int strokeColor = ContextCompat.getColor(context, isError ? R.color.nc_danger : R.color.nc_accent);

        selectionFillPaint.setColor(fillColor);
        selectionFillPaint.setAlpha((int) (210f * selectionAlpha));

        selectionStrokePaint.setColor(strokeColor);
        selectionStrokePaint.setAlpha((int) (185f * selectionAlpha));

        int startLine = layout.getLineForOffset(selStartIndex);
        int endLine = layout.getLineForOffset(selEndIndex);

        if (startLine == endLine && !currentPillRect.isEmpty()) {
            canvas.drawRoundRect(currentPillRect, corner, corner, selectionFillPaint);
            canvas.drawRoundRect(currentPillRect, corner, corner, selectionStrokePaint);
        } else {
            float padX = 4f * density;
            float padY = 1.5f * density;
            for (int line = startLine; line <= endLine; line++) {
                int lineStart = (line == startLine) ? selStartIndex : layout.getLineStart(line);
                int lineEnd = (line == endLine) ? selEndIndex : layout.getLineEnd(line);
                if (lineEnd <= lineStart) continue;
                float x1 = layout.getPrimaryHorizontal(lineStart) + getPaddingLeft();
                float x2 = layout.getPrimaryHorizontal(lineEnd) + getPaddingLeft();
                float left = Math.min(x1, x2) - padX;
                float right = Math.max(x1, x2) + padX;
                float top = layout.getLineTop(line) + getPaddingTop() + padY;
                float bottom = layout.getLineBottom(line) + getPaddingTop() - padY;
                lineTempRect.set(left, top, right, bottom);
                canvas.drawRoundRect(lineTempRect, corner, corner, selectionFillPaint);
                canvas.drawRoundRect(lineTempRect, corner, corner, selectionStrokePaint);
            }
        }
    }

    private boolean computeSingleLineBounds(int start, int end, RectF out) {
        Layout layout = getLayout();
        if (layout == null || start < 0 || end <= start || end > length()) return false;
        int startLine = layout.getLineForOffset(start);
        int endLine = layout.getLineForOffset(end);
        if (startLine != endLine) return false;

        float density = context.getResources().getDisplayMetrics().density;
        float padX = 4f * density;
        float padY = 1.5f * density;
        float x1 = layout.getPrimaryHorizontal(start) + getPaddingLeft();
        float x2 = layout.getPrimaryHorizontal(end) + getPaddingLeft();
        out.set(
                Math.min(x1, x2) - padX,
                layout.getLineTop(startLine) + getPaddingTop() + padY,
                Math.max(x1, x2) + padX,
                layout.getLineBottom(startLine) + getPaddingTop() - padY
        );
        return true;
    }

    public void highlightSelection() {
        if (internFormula == null) {
            animateSelectionTo(-1, -1, TokenSelectionType.USER_SELECTION);
            return;
        }

        int selectionStartIndex = internFormula.getExternSelectionStartIndex();
        int selectionEndIndex = internFormula.getExternSelectionEndIndex();
        TokenSelectionType selectionType = internFormula.getExternSelectionType();

        if (selectionStartIndex < 0 || selectionEndIndex < 0
                || selectionStartIndex >= selectionEndIndex
                || selectionEndIndex > length()) {
            animateSelectionTo(-1, -1, TokenSelectionType.USER_SELECTION);
            return;
        }

        animateSelectionTo(selectionStartIndex, selectionEndIndex, selectionType);
    }

    private void animateSelectionTo(int start, int end, TokenSelectionType type) {
        if (selectionAnimator != null) {
            selectionAnimator.cancel();
        }

        if (start < 0 || end <= start) {
            if (selectionAlpha <= 0f) {
                selStartIndex = -1;
                selEndIndex = -1;
                return;
            }
            startSelectionAlpha = selectionAlpha;
            targetSelectionAlpha = 0f;
            selectionAnimator = ValueAnimator.ofFloat(0f, 1f).setDuration(140L);
            selectionAnimator.setInterpolator(selectionEase);
            selectionAnimator.addUpdateListener(anim -> {
                float f = (float) anim.getAnimatedValue();
                selectionAlpha = startSelectionAlpha + (targetSelectionAlpha - startSelectionAlpha) * f;
                if (selectionAlpha <= 0.01f) {
                    selStartIndex = -1;
                    selEndIndex = -1;
                }
                invalidate();
            });
            selectionAnimator.start();
            return;
        }

        boolean wasHidden = (selStartIndex < 0 || selectionAlpha <= 0.05f);
        selStartIndex = start;
        selEndIndex = end;
        currentSelectionType = type;

        post(() -> {
            if (selectionAnimator != null) selectionAnimator.cancel();
            boolean computed = computeSingleLineBounds(selStartIndex, selEndIndex, targetPillRect);
            if (wasHidden || !computed || currentPillRect.isEmpty()) {
                currentPillRect.set(targetPillRect);
                startPillRect.set(targetPillRect);
            } else {
                startPillRect.set(currentPillRect);
            }

            startSelectionAlpha = selectionAlpha;
            targetSelectionAlpha = 1f;

            selectionAnimator = ValueAnimator.ofFloat(0f, 1f).setDuration(wasHidden ? 170L : 210L);
            selectionAnimator.setInterpolator(selectionEase);
            selectionAnimator.addUpdateListener(anim -> {
                float f = (float) anim.getAnimatedValue();
                selectionAlpha = startSelectionAlpha + (targetSelectionAlpha - startSelectionAlpha) * f;
                currentPillRect.set(
                        startPillRect.left + (targetPillRect.left - startPillRect.left) * f,
                        startPillRect.top + (targetPillRect.top - startPillRect.top) * f,
                        startPillRect.right + (targetPillRect.right - startPillRect.right) * f,
                        startPillRect.bottom + (targetPillRect.bottom - startPillRect.bottom) * f
                );
                invalidate();
            });
            selectionAnimator.start();
        });
    }

    public void setParseErrorCursorAndSelection() {
        internFormula.selectParseErrorTokenAndSetCursor();
        highlightSelection();
        setSelection(absoluteCursorPosition);
    }

    public void handleKeyEvent(int resource, String name) {
        if (resource == R.id.formula_editor_keyboard_decimal_mark) {
            int cursor = getSelectionStart();
            String text = getText().toString();

            if (cursor > 0 && cursor <= text.length() && text.charAt(cursor - 1) == '.') {
                try {
                    boolean autoZeroInserted = false;

                    if (cursor >= 2 && text.charAt(cursor - 2) == '0') {
                        if (cursor >= 3) {
                            char charBeforeZero = text.charAt(cursor - 3);
                            if (!Character.isDigit(charBeforeZero)) {
                                autoZeroInserted = true;
                            }
                        }
                    }

                    internFormula.handleKeyInput(R.id.formula_editor_keyboard_delete, context, "");

                    if (autoZeroInserted) {
                        internFormula.handleKeyInput(R.id.formula_editor_keyboard_delete, context, "");
                    }

                    addTokens(java.util.Collections.singletonList(
                            new InternToken(InternTokenType.OPERATOR, Operators.STRING_CONCAT.name())
                    ));
                    return;
                } catch (Exception e) {
                    Log.e(TAG, "Ошибка при автозамене на STRING_CONCAT", e);
                }
            }
        }

        internFormula.handleKeyInput(resource, context, name);
        pushToHistoryAndRefreshPreviewString();
    }

    public String getStringFromInternFormula() {
        return internFormula.getExternFormulaString();
    }

    public String getSelectedTextFromInternFormula() {
        return internFormula.getSelectedText();
    }

    public boolean isSelectedTokenFirstParamOfRegularExpression() {
        return internFormula.isSelectedTokenFirstParamOfRegularExpression();
    }

    public void overrideSelectedText(String string) {
        internFormula.overrideSelectedText(string, context);
        pushToHistoryAndRefreshPreviewString();
    }

    public boolean hasChanges() {
        return history != null && history.hasUnsavedChanges();
    }

    public void formulaSaved() {
        history.changesSaved();
    }

    public void endEdit() {
        history.clear();
    }

    public void quickSelect() {
        internFormula.selectWholeFormula();
        highlightSelection();
    }

    public boolean undo() {
        if (!history.undoIsPossible()) {
            return false;
        }
        UndoState previousState = history.backward();
        if (previousState != null) {
            internFormula = previousState.internFormulaState.createInternFormulaFromState();
            internFormula.generateExternFormulaStringAndInternExternMapping(context);
            internFormula.updateInternCursorPosition();
            updateTextAndCursorFromInternFormula();
        }

        formulaEditorFragment.refreshFormulaPreviewString(internFormula.getExternFormulaString());
        return true;
    }

    public boolean redo() {
        if (!history.redoIsPossible()) {
            return false;
        }
        UndoState nextStep = history.forward();
        if (nextStep != null) {
            internFormula = nextStep.internFormulaState.createInternFormulaFromState();
            internFormula.generateExternFormulaStringAndInternExternMapping(context);
            internFormula.updateInternCursorPosition();
            updateTextAndCursorFromInternFormula();
        }
        formulaEditorFragment.refreshFormulaPreviewString(internFormula.getExternFormulaString());
        return true;
    }

    private String updateTextAndCursorFromInternFormula() {
        String newExternFormulaString = internFormula.getExternFormulaString();
        setText(
                FormulaSpannableStringBuilder.buildSpannableFormulaString(context,
                        newExternFormulaString, getTextSize()));
        applyFoldedSpans();
        absoluteCursorPosition = internFormula.getExternCursorPosition();
        if (absoluteCursorPosition > length()) {
            absoluteCursorPosition = length();
        }

        highlightSelection();
        return newExternFormulaString;
    }

    @Override
    public boolean onTouch(View view, MotionEvent motion) {
        return gestureDetector.onTouchEvent(motion);
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return false;
    }

    public InternFormulaParser getFormulaParser() {
        return internFormula.getInternFormulaParser();
    }

    public boolean isDoNotMoveCursorOnTab() {
        return false;
    }

    public FormulaEditorHistory getHistory() {
        return history;
    }

    public boolean isThereSomethingToDelete() {
        if (internFormula == null) {
            return false;
        }
        return internFormula.isThereSomethingToDelete();
    }

    public int getIndexOfCorrespondingRegularExpression() {
        return internFormula.getIndexOfCorrespondingRegularExpression();
    }

    public void setSelectionToFirstParamOfRegularExpressionAtInternalIndex(int indexOfRegularExpression) {
        internFormula.setSelectionToFirstParamOfRegularExpressionAtInternalIndex(indexOfRegularExpression);
        highlightSelection();
    }

    public InternFormula getInternFormula() {
        return internFormula;
    }

    private void showFoldPopup(final int bracketIndex, boolean isFolded, float x, float y) {
        if (foldButtonPopup == null) {
            float density = getContext().getResources().getDisplayMetrics().density;
            foldButton = new Button(getContext());
            foldButton.setTextSize(12);
            foldButton.setPadding((int) (14 * density), (int) (7 * density), (int) (14 * density), (int) (7 * density));
            foldButton.setAllCaps(false);

            GradientDrawable gd = new GradientDrawable();
            gd.setColor(ContextCompat.getColor(getContext(), R.color.nc_surface_elevated));
            gd.setStroke(Math.max(1, (int) density), ContextCompat.getColor(getContext(), R.color.nc_outline));
            gd.setCornerRadius(14f * density);
            foldButton.setBackground(gd);
            foldButton.setTextColor(ContextCompat.getColor(getContext(), R.color.nc_text_primary));

            foldButtonPopup = new PopupWindow(foldButton,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);

            foldButtonPopup.setFocusable(false);
            foldButtonPopup.setOutsideTouchable(true);
        }

        String buttonText = isFolded
                ? getContext().getString(R.string.formula_unfold)
                : getContext().getString(R.string.formula_fold);

        foldButton.setText(buttonText);
        foldButton.setOnClickListener(v -> {
            toggleFold(bracketIndex);
            foldButtonPopup.dismiss();
        });

        if (getWindowToken() != null) {
            int[] location = new int[2];
            getLocationOnScreen(location);
            int popupX = location[0] + (int) x - 100;
            int popupY = location[1] + (int) y - 140;

            foldButtonPopup.showAtLocation(this, Gravity.NO_GRAVITY, popupX, popupY);
        }
    }

    private void checkForBracketNearCursor() {
        String text = getText().toString();
        int cursor = getSelectionStart();
        int bracketIndex = -1;

        if (cursor > 0 && text.charAt(cursor - 1) == '(') {
            bracketIndex = cursor - 1;
        } else if (cursor < text.length() && text.charAt(cursor) == '(') {
            bracketIndex = cursor;
        } else if (cursor > 0 && text.charAt(cursor - 1) == ')') {
            bracketIndex = cursor - 1;
        } else if (cursor < text.length() && text.charAt(cursor) == ')') {
            bracketIndex = cursor;
        }

        if (bracketIndex != -1) {
            int matchingIndex = findMatchingBracket(text, bracketIndex);
            if (matchingIndex != -1) {
                int openingIndex = (text.charAt(bracketIndex) == '(') ? bracketIndex : matchingIndex;
                int occurrence = getOpeningBracketOccurrenceIndex(text, openingIndex);
                boolean isFolded = foldedBracketOccurrences.contains(occurrence);

                Layout layout = getLayout();
                if (layout != null) {
                    int line = layout.getLineForOffset(bracketIndex);
                    float x = layout.getPrimaryHorizontal(bracketIndex) + getPaddingLeft();
                    float y = layout.getLineBaseline(line) + layout.getLineAscent(line);

                    showFoldPopup(bracketIndex, isFolded, x, y);
                }
                return;
            }
        }

        hideFoldPopup();
    }

    public static int findMatchingBracket(String text, int index) {
        if (index < 0 || index >= text.length()) return -1;
        char c = text.charAt(index);
        if (c == '(') {
            int depth = 0;
            for (int i = index; i < text.length(); i++) {
                if (text.charAt(i) == '(') depth++;
                else if (text.charAt(i) == ')') {
                    depth--;
                    if (depth == 0) return i;
                }
            }
        } else if (c == ')') {
            int depth = 0;
            for (int i = index; i >= 0; i--) {
                if (text.charAt(i) == ')') depth++;
                else if (text.charAt(i) == '(') {
                    depth--;
                    if (depth == 0) return i;
                }
            }
        }
        return -1;
    }

    private int getOpeningBracketOccurrenceIndex(String text, int openingBracketIndex) {
        int occurrence = 0;
        for (int i = 0; i < openingBracketIndex; i++) {
            if (text.charAt(i) == '(') {
                occurrence++;
            }
        }
        return occurrence;
    }

    public void applyFoldedSpans() {
        Spannable spannable = getText();
        String text = spannable.toString();

        FoldedFormulaSpan[] oldSpans = spannable.getSpans(0, spannable.length(), FoldedFormulaSpan.class);
        for (FoldedFormulaSpan span : oldSpans) {
            spannable.removeSpan(span);
        }

        int occurrence = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '(') {
                if (foldedBracketOccurrences.contains(occurrence)) {
                    int closingIndex = findMatchingBracket(text, i);
                    if (closingIndex != -1 && closingIndex > i + 1) {
                        spannable.setSpan(
                                new FoldedFormulaSpan(getTextSize()),
                                i + 1,
                                closingIndex,
                                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                        );
                    }
                }
                occurrence++;
            }
        }
    }

    private void toggleFold(int bracketIndex) {
        String text = getText().toString();
        if (bracketIndex < 0 || bracketIndex >= text.length()) return;

        char c = text.charAt(bracketIndex);
        int openingIndex = (c == '(') ? bracketIndex : findMatchingBracket(text, bracketIndex);
        if (openingIndex == -1) return;

        int occurrence = getOpeningBracketOccurrenceIndex(text, openingIndex);
        if (foldedBracketOccurrences.contains(occurrence)) {
            foldedBracketOccurrences.remove(occurrence);
        } else {
            foldedBracketOccurrences.add(occurrence);
        }

        updateTextAndCursorFromInternFormula();
    }

    private void hideFoldPopup() {
        if (foldButtonPopup != null && foldButtonPopup.isShowing()) {
            foldButtonPopup.dismiss();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(cursorAnimation);
        if (selectionAnimator != null) selectionAnimator.cancel();
        hideFoldPopup();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        absoluteCursorPosition = selStart;

        post(() -> checkForBracketNearCursor());
    }
}
