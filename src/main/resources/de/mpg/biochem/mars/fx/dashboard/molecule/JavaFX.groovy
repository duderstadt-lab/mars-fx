#@ MoleculeArchive archive
#@ Molecule molecule
#@OUTPUT javafx.scene.Node node

import javafx.scene.chart.LineChart
import javafx.scene.chart.NumberAxis
import javafx.scene.chart.XYChart

String x = {{column_x}}
String y = {{column_y}}

def series = new XYChart.Series<Number, Number>()
for (int row = 0; row < molecule.getTable().getRowCount(); row++)
	series.getData().add(new XYChart.Data<Number, Number>(molecule.getTable().getValue(x, row), molecule.getTable().getValue(y, row)))

def xAxis = new NumberAxis()
xAxis.setLabel(x)
def yAxis = new NumberAxis()
yAxis.setLabel(y)
yAxis.setForceZeroInRange(false)
node = new LineChart<Number, Number>(xAxis, yAxis)
node.setAnimated(false)
node.setCreateSymbols(false)
node.setLegendVisible(false)
node.getData().add(series)
