package dev.konraditurbe.osmosis.ui

import android.content.Context
import android.util.AttributeSet
import com.google.android.material.card.MaterialCardView

/**
 * Rounded 1:1 square media cell so gallery thumbnails never stretch or squash across phones,
 * tablets, portrait, or landscape.
 */
class SquareCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.materialCardViewStyle,
) : MaterialCardView(context, attrs, defStyleAttr) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Keep height strictly equal to measured width for crisp square tiles.
        super.onMeasure(widthMeasureSpec, widthMeasureSpec)
    }
}
