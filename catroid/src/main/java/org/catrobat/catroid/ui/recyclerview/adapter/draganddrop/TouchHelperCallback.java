package org.catrobat.catroid.ui.recyclerview.adapter.draganddrop;

import org.catrobat.catroid.ui.design.MotionKit;
import org.catrobat.catroid.ui.recyclerview.adapter.RVAdapter;

import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

public class TouchHelperCallback extends ItemTouchHelper.Callback {

	public static final String TAG = TouchHelperCallback.class.getSimpleName();

	private final TouchHelperAdapterInterface adapterInterface;

	public TouchHelperCallback(TouchHelperAdapterInterface adapterInterface) {
		this.adapterInterface = adapterInterface;
	}

	@Override
	public int getMovementFlags(RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder) {
		final int dragFlags = ItemTouchHelper.UP | ItemTouchHelper.DOWN;
		return makeMovementFlags(dragFlags, 0);
	}

	@Override
	public boolean onMove(RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder, RecyclerView.ViewHolder target) {
		return adapterInterface.onItemMove(viewHolder.getAdapterPosition(), target.getAdapterPosition());
	}

	@Override
	public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
		super.onSelectedChanged(viewHolder, actionState);
		if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
			MotionKit.onDragStateChanged(viewHolder.itemView, true);
		}
	}

	@Override
	public void clearView(RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder) {
		super.clearView(recyclerView, viewHolder);
		MotionKit.onDragStateChanged(viewHolder.itemView, false);
		RecyclerView.Adapter<?> adapter = recyclerView.getAdapter();
		if (adapter instanceof RVAdapter) {
			((RVAdapter<?>) adapter).refreshVisibleCardCorners(recyclerView);
		}
	}

	@Override
	public boolean isLongPressDragEnabled() {
		return false;
	}

	@Override
	public void onSwiped(RecyclerView.ViewHolder viewHolder, int direction) {
	}
}