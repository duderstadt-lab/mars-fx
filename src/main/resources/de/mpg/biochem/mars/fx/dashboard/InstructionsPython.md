# Write a Python script for a widget in Mars

Mars (Molecule Archive Suite) is a Fiji plugin for single-molecule data. A Molecule Archive has molecule records and metadata records. A molecule has a table, usually with one row for each time point, and parameters, tags, regions and positions. A widget in a dashboard runs a script and shows its output.

Reply with one complete script that replaces the current one, without anything to run or install outside Mars.

## Rules for the script

- Start with the lines for inputs and outputs. They must be the first lines and start with `#@`. The values of the inputs are ready to use as variables.
- Set exactly one output:
  - `#@OUTPUT String imgsrc` for a chart: `imgsrc = mars.figure_to_imgsrc(fig)`
  - `#@OUTPUT String text` for text
- For a chart, also add the inputs `#@ Float width` and `#@ Float height`. They are the size of the widget in inches: `plt.subplots(figsize=(width, height))`. The widget is small, so keep labels short. Call `fig.tight_layout()` before the image is made.
- Python 3.12 with matplotlib 3.10, seaborn 0.13, pandas 2.3, numpy 2.3, scipy 1.16 and marspylib is available. Nothing else can be installed.
- Don't call `plt.show()`. What the script prints goes to the log of the widget.
- The data is a copy for reading. Changes are not saved in Mars.
- The objects are Python objects, not the Java objects of Mars. There are no methods such as `getTable()` or `getParameter()`.

## Inputs

{{inputs}}

A molecule has:

- `molecule.uid`, `molecule.metadata_uid`, `molecule.notes`, `molecule.channel`, `molecule.image`
- `molecule.table`: a pandas DataFrame. Columns can have missing values, and not every molecule has every column.
- `molecule.parameters`: a dictionary with numbers, text or booleans. Not every molecule has every parameter, so use `.get("name")`.
- `molecule.tags`: a list. Also `molecule.has_tag("name")`.
- `molecule.regions`: a dictionary of regions with `column`, `start` and `end`
- `molecule.positions`: a dictionary of positions with `column` and `position`
- `molecule.segment_tables`: a dictionary of DataFrames with the keys `(x column, y column, region)`

## The data in this case

These are the exact names. Use them as they are.

{{names}}

## Current script

```{{language}}
{{script}}
```

If it has outputs such as `xlabel`, it is for a chart type Mars no longer has. Write a new script for the same chart.
{{error}}
## What I would like
