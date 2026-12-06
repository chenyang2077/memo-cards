package com.example.myapplication;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.List;
import java.util.Locale;

public class SearchAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_FILE = 0;
    private static final int TYPE_LINE = 1;

    /** 一条搜索结果：文件模式只看 file / count，行模式看 file / lineNo / text */
    public static class Hit {
        public final File file;
        public final int lineNo;
        public final String text;
        public final int count;
        public final String path;

        public Hit(File file, String path, int lineNo, String text, int count) {
            this.file = file;
            this.path = path;
            this.lineNo = lineNo;
            this.text = text;
            this.count = count;
        }
    }

    public interface Listener {
        void onHitClick(Hit hit);
    }

    private final List<Hit> data;
    private final boolean lineMode;
    private final Listener listener;

    public SearchAdapter(List<Hit> data, boolean lineMode, Listener listener) {
        this.data = data;
        this.lineMode = lineMode;
        this.listener = listener;
    }

    @Override
    public int getItemViewType(int position) {
        return lineMode ? TYPE_LINE : TYPE_FILE;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_LINE) {
            return new LineVH(inflater.inflate(R.layout.item_search_line, parent, false));
        }
        return new FileVH(inflater.inflate(R.layout.item_search_file, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Hit hit = data.get(position);
        if (holder instanceof LineVH) {
            LineVH h = (LineVH) holder;
            h.header.setText(String.format(Locale.getDefault(), "%s : %d 行", hit.path, hit.lineNo));
            h.line.setText(hit.text);
        } else {
            FileVH h = (FileVH) holder;
            h.name.setText(hit.file.getName());
            h.path.setText(hit.path);
            h.count.setText(hit.count + " 处");
        }
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onHitClick(hit);
        });
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    static class FileVH extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name;
        final TextView path;
        final TextView count;

        FileVH(@NonNull View v) {
            super(v);
            icon = v.findViewById(R.id.iv_icon);
            name = v.findViewById(R.id.tv_name);
            path = v.findViewById(R.id.tv_path);
            count = v.findViewById(R.id.tv_count);
        }
    }

    static class LineVH extends RecyclerView.ViewHolder {
        final TextView header;
        final TextView line;

        LineVH(@NonNull View v) {
            super(v);
            header = v.findViewById(R.id.tv_header);
            line = v.findViewById(R.id.tv_line);
        }
    }
}