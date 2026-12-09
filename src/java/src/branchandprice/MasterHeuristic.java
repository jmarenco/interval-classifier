package branchandprice;

import java.util.HashMap;
import java.util.Map;

import general.Cluster;
import general.ClusterReductor;
import general.Point;

public class MasterHeuristic
{
	private Master _rmp;
	private MasterWithRebuild _model;
	private Map<Cluster, Double> _solution;
	private double _objective;
	
	public MasterHeuristic(Master rmp)
	{
		_rmp = rmp;
	}
	
	public double solve(long timeLimit)
	{
		_model = new MasterWithRebuild(_rmp.getInstance(), true);
		
		for(Column column: _rmp.getColumns()) if( _model.getColumns().stream().allMatch(c -> !c.getCluster().equals(column.getCluster())) )
			_model.addColumn(column.getCluster());
		
		if( _model.solve(timeLimit) )
		{
			double[] outliers = _model.getOutliers();
			Map<Cluster, Double> solution = _model.getSolution();

			_solution = new HashMap<Cluster, Double>();
			for(Cluster cluster: solution.keySet())
				_solution.put(removeOutliers(cluster, outliers), solution.get(cluster));

			_objective = _model.getObjValue();
		}
		
		_model.close();
		_solution = ClusterReductor.reduce(_rmp.getInstance(), _solution);
		
		return _objective;
	}
	
	private Cluster removeOutliers(Cluster cluster, double[] outliers)
	{
		Cluster ret = Cluster.clonedFrom(cluster);
		
		for(Point point: cluster.asArrayList()) if( outliers[point.getId()] < 0.9 )
			ret.remove(point);
		
		return ret;
	}
	
	public Map<Cluster, Double> getSolution()
	{
		return _solution;
	}
	
	public double getObjective()
	{
		return _objective;
	}
}
