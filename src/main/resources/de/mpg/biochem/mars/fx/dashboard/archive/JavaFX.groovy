#@ MoleculeArchive archive
#@OUTPUT javafx.scene.Node node

import javafx.scene.chart.BarChart
import javafx.scene.chart.CategoryAxis
import javafx.scene.chart.NumberAxis
import javafx.scene.chart.XYChart

// The number of molecules with each tag
def counts = new TreeMap<String, Integer>()
archive.getMoleculeUIDs().each { uid ->
	archive.moleculeTags(uid).each { tag -> counts[tag] = (counts[tag] ?: 0) + 1 }
}

def series = new XYChart.Series<String, Number>()
counts.each { tag, count -> series.getData().add(new XYChart.Data<String, Number>(tag, count)) }

def yAxis = new NumberAxis()
yAxis.setLabel("Molecules")
node = new BarChart<String, Number>(new CategoryAxis(), yAxis)
node.setAnimated(false)
node.setLegendVisible(false)
node.getData().add(series)
