#@ MarsTable table
#@OUTPUT String text

text = table.getColumnHeadingList().collect { column ->
	"${column}: average ${table.mean(column)}"
}.join("\n")
