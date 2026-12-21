package uz.carhome;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Grid of all installed apps. Also used to pick an app for a dock slot. */
public class AppsActivity extends Activity {

    static final String EXTRA_PICK = "pick";
    static final String EXTRA_PACKAGE = "pkg";

    private final List<ResolveInfo> apps = new ArrayList<>();
    private PackageManager pm;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final boolean pick = getIntent().getBooleanExtra(EXTRA_PICK, false);
        final float d = getResources().getDisplayMetrics().density;
        pm = getPackageManager();

        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            if (!ri.activityInfo.packageName.equals(getPackageName())) apps.add(ri);
        }
        Collections.sort(apps, (a, b) ->
                a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString()));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (16 * d), (int) (12 * d), (int) (16 * d), (int) (12 * d));

        TextView title = new TextView(this);
        title.setText(pick ? "Choose an app for this dock button" : "All apps");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setPadding(0, 0, 0, (int) (10 * d));
        root.addView(title);

        GridView grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth((int) (120 * d));
        grid.setVerticalSpacing((int) (10 * d));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setAdapter(new BaseAdapter() {
            @Override
            public int getCount() {
                return apps.size();
            }

            @Override
            public Object getItem(int position) {
                return apps.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                LinearLayout cell;
                ImageView icon;
                TextView label;
                if (convertView == null) {
                    cell = new LinearLayout(AppsActivity.this);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER);
                    cell.setPadding(0, (int) (8 * d), 0, (int) (8 * d));
                    cell.setLayoutParams(new AbsListView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, (int) (110 * d)));
                    cell.setBackgroundResource(R.drawable.btn);
                    icon = new ImageView(AppsActivity.this);
                    icon.setLayoutParams(new LinearLayout.LayoutParams((int) (60 * d), (int) (60 * d)));
                    label = new TextView(AppsActivity.this);
                    label.setTextColor(Color.WHITE);
                    label.setTextSize(14);
                    label.setSingleLine(true);
                    label.setGravity(Gravity.CENTER);
                    label.setPadding((int) (4 * d), (int) (6 * d), (int) (4 * d), 0);
                    cell.addView(icon);
                    cell.addView(label);
                } else {
                    cell = (LinearLayout) convertView;
                    icon = (ImageView) cell.getChildAt(0);
                    label = (TextView) cell.getChildAt(1);
                }
                ResolveInfo ri = apps.get(position);
                icon.setImageDrawable(ri.loadIcon(pm));
                label.setText(ri.loadLabel(pm));
                return cell;
            }
        });

        grid.setOnItemClickListener((parent, view, position, id) -> {
            ResolveInfo ri = apps.get(position);
            String pkg = ri.activityInfo.packageName;
            if (pick) {
                setResult(RESULT_OK, new Intent().putExtra(EXTRA_PACKAGE, pkg));
            } else {
                Intent i = new Intent(Intent.ACTION_MAIN);
                i.addCategory(Intent.CATEGORY_LAUNCHER);
                i.setClassName(pkg, ri.activityInfo.name);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            }
            finish();
        });

        root.addView(grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
    }
}
