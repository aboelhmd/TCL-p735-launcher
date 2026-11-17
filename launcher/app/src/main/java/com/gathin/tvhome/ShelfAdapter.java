package com.gathin.tvhome;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** The cards of the Keep watching shelf (res/layout/item_shelf_card.xml). */
final class ShelfAdapter extends RecyclerView.Adapter<ShelfAdapter.Holder> {

    interface Listener {
        void onShelfOpen(WatchRows.Row row);

        /** A key pressed on a card. Returns true to consume it. */
        boolean onShelfKey(int position, int itemCount, android.view.KeyEvent event);

        void onShelfFocused(int position);

        /** OK held on a card: offers to hide that card's app from the shelf. */
        void onShelfLongPress(WatchRows.Row row);
    }

    /** Width of a card's own area in dp (the 176 dp slot less its 6 dp margins), for the progress bar. */
    private static final int CARD_DP = 164;

    private final Context context;
    private final Listener listener;
    private final PosterCache posters;
    private final float density;
    private final boolean animations;
    private final android.util.LruCache<String, Drawable> icons = new android.util.LruCache<>(24);
    private List<WatchRows.Row> rows = new ArrayList<>();

    ShelfAdapter(Context context, Listener listener, PosterCache posters, boolean animations) {
        this.context = context;
        this.listener = listener;
        this.posters = posters;
        this.density = context.getResources().getDisplayMetrics().density;
        this.animations = animations;
    }

    void setRows(List<WatchRows.Row> next) {
        rows = new ArrayList<>(next);
        notifyDataSetChanged();
    }

    List<WatchRows.Row> rows() {
        return rows;
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(context).inflate(R.layout.item_shelf_card, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        final WatchRows.Row r = rows.get(position);
        h.title.setText(r.title);
        h.sub.setText(r.subtitle == null ? "" : r.subtitle);
        h.sub.setVisibility(r.subtitle == null ? View.GONE : View.VISIBLE);
        h.app.setImageDrawable(icon(r.pkg));

        boolean hasProgress = r.progress >= 0f;
        h.track.setVisibility(hasProgress ? View.VISIBLE : View.GONE);
        h.bar.setVisibility(hasProgress ? View.VISIBLE : View.GONE);
        if (hasProgress) {
            ViewGroup.LayoutParams lp = h.bar.getLayoutParams();
            lp.width = Math.max((int) (3 * density), (int) (r.progress * CARD_DP * density));
            h.bar.setLayoutParams(lp);
        }

        h.poster.setImageDrawable(null);
        h.poster.setTag(r.poster);
        if (r.poster != null) {
            Bitmap hit = posters.peek(r.poster);
            if (hit != null) h.poster.setImageBitmap(hit);
            else posters.load(r.poster, (url, b) -> {
                // The holder may have been recycled for another card while the picture came in.
                if (url.equals(h.poster.getTag())) h.poster.setImageBitmap(b);
            });
        }

        h.card.setOnClickListener(v -> listener.onShelfOpen(r));
        h.card.setOnLongClickListener(v -> {
            listener.onShelfLongPress(r);
            return true;
        });
        h.card.setOnKeyListener((v, keyCode, event) -> {
            int p = h.getBindingAdapterPosition();
            return p != RecyclerView.NO_POSITION && listener.onShelfKey(p, getItemCount(), event);
        });
        h.card.setOnFocusChangeListener((v, focused) -> {
            if (animations) v.animate().scaleX(focused ? 1.05f : 1f).scaleY(focused ? 1.05f : 1f).setDuration(140).start();
            if (focused) {
                int p = h.getBindingAdapterPosition();
                if (p != RecyclerView.NO_POSITION) listener.onShelfFocused(p);
            }
        });
    }

    private Drawable icon(String pkg) {
        Drawable d = icons.get(pkg);
        if (d != null) return d;
        try {
            d = context.getPackageManager().getApplicationIcon(pkg);
            icons.put(pkg, d);
        } catch (PackageManager.NameNotFoundException e) {
            d = null;
        }
        return d;
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final FrameLayout card;
        final ImageView poster;
        final ImageView app;
        final TextView title;
        final TextView sub;
        final View track;
        final View bar;

        Holder(View v) {
            super(v);
            card = v.findViewById(R.id.shelfCard);
            card.setClipToOutline(true);
            poster = v.findViewById(R.id.shelfPoster);
            app = v.findViewById(R.id.shelfApp);
            title = v.findViewById(R.id.shelfTitle);
            sub = v.findViewById(R.id.shelfSub);
            track = v.findViewById(R.id.shelfTrack);
            bar = v.findViewById(R.id.shelfBar);
        }
    }
}
