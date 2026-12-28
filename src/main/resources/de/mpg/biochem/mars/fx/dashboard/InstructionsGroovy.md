# Write a Groovy script for a widget in Mars

Mars (Molecule Archive Suite) is a Fiji plugin for single-molecule data. A Molecule Archive has molecule records and metadata records. A molecule has a table, usually with one row for each time point, and parameters, tags, regions and positions. A widget in a dashboard runs a script and shows its output.

Reply with one complete script that replaces the current one.

## Rules for the script

- Start with the lines for inputs and outputs. They must be the first lines and start with `#@`. The values of the inputs are ready to use as variables.
- Set exactly one output, without declaring it again with `def`:
  - `#@OUTPUT javafx.scene.Node node` for a chart or other JavaFX content
  - `#@OUTPUT String text` for text. Use `.toString()` for text with `${}`.
- The script doesn't run on the JavaFX thread. Make the chart with all its data before the end of the script, and use `Platform.runLater` for changes after that. Turn animations off.
- What the script prints goes to the log of the widget.
- The objects are the ones open in Mars, so changes are real. Don't change the data unless I ask for it. After changing a molecule call `archive.put(molecule)`.

## Inputs

{{inputs}}

A `Molecule` has `getUID()`, `getMetadataUID()`, `getNotes()`, `getTable()`, `getParameters()`, `getParameter("name")` (NaN if missing), `hasParameter("name")`, `getTags()`, `hasTag("name")`, `getRegion("name")` and `getPosition("name")`.

A `MarsTable` has `getRowCount()`, `getColumnHeadingList()`, `hasColumn("name")`, `getValue("name", row)`, `getColumnAsDoubles("name")`, `mean("name")`, `min("name")`, `max("name")` and `std("name")`.

## The data in this case

These are the exact names. Use them as they are.

{{names}}

## Current script

```{{language}}
{{script}}
```

If it has outputs such as `xlabel`, it is for a chart type Mars no longer has. Write a new script for the same chart with a JavaFX chart as `node`.
{{error}}
## What I would like
